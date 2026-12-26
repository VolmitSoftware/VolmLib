package art.arcane.volmlib.nativelib.common.block;

import art.arcane.volmlib.nativelib.block.SurvivalAnswer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Asks the server's own canSurvive rule whether a plant stands on a ground block, in a tiny level holding just the two.
 * The Bukkit natives compile this class and the modded loaders compile the same file from the native sources jar.
 */
public final class GroundSurvival {
    private static final Logger LOG = Logger.getLogger("VolmLib-Native");
    private static final BlockPos PLANT_POS = new BlockPos(0, 64, 0);
    private static final BlockPos GROUND_POS = PLANT_POS.below();
    private static final int MIN_BUILD_Y = -64;
    private static final int BUILD_HEIGHT = 384;
    // Decoration runs before a chunk is lit, where vanilla's own features read darkness and put mushrooms on any solid
    // block. Darkness would refuse crops, which need 8 or more, so this sits between that and the 13 mushrooms refuse.
    private static final int LIGHT_EVERY_PLANT_ACCEPTS = 10;

    private final Map<BlockState, Map<BlockState, SurvivalAnswer>> answers = new ConcurrentHashMap<>();
    private final Map<BlockState, SurvivalAnswer> survivesSomewhere = new ConcurrentHashMap<>();
    private final Set<Block> plantsWarnedAbout = ConcurrentHashMap.newKeySet();

    // Plain reads first: computeIfAbsent would hold a map bin locked while a rule runs, stalling other generator threads.
    public SurvivalAnswer canSurviveOn(BlockState plant, BlockState ground) {
        Map<BlockState, SurvivalAnswer> grounds = answers.get(plant);
        if (grounds == null) {
            grounds = answers.computeIfAbsent(plant, ignored -> new ConcurrentHashMap<>());
        }
        SurvivalAnswer known = grounds.get(ground);
        if (known == null) {
            known = decide(plant, ground);
            grounds.put(ground, known);
        }
        return known;
    }

    public void forgetRules() {
        answers.clear();
        survivesSomewhere.clear();
        plantsWarnedAbout.clear();
    }

    private SurvivalAnswer decide(BlockState plant, BlockState ground) {
        if (ground.isAir() || isDeadBushOnGrass(plant, ground)) {
            return SurvivalAnswer.FAILS;
        }
        SurvivalAnswer onThisGround = ask(plant, ground);
        if (onThisGround != SurvivalAnswer.FAILS) {
            return onThisGround;
        }
        // Wall and ceiling blocks fail on every ground, which says nothing about the ground they were decorated onto.
        return switch (survivesOnSomeGround(plant)) {
            case SURVIVES -> SurvivalAnswer.FAILS;
            case FAILS -> SurvivalAnswer.SURVIVES;
            case UNANSWERED -> SurvivalAnswer.UNANSWERED;
        };
    }

    // Vanilla allows this, but packs mix dead bushes with other plants for their sandy patches, and blacklisting grass
    // on such a decorator would take the other plants off the grass too.
    private static boolean isDeadBushOnGrass(BlockState plant, BlockState ground) {
        return plant.getBlock() == Blocks.DEAD_BUSH && ground.getBlock() == Blocks.GRASS_BLOCK;
    }

    private SurvivalAnswer survivesOnSomeGround(BlockState plant) {
        SurvivalAnswer known = survivesSomewhere.get(plant);
        if (known == null) {
            known = askEveryGround(plant);
            survivesSomewhere.put(plant, known);
        }
        return known;
    }

    // A ground the rule can't be asked about might be the one the plant rests on, so without a yes it leaves no answer.
    private SurvivalAnswer askEveryGround(BlockState plant) {
        SurvivalAnswer onEveryGround = SurvivalAnswer.FAILS;
        for (Block block : BuiltInRegistries.BLOCK) {
            SurvivalAnswer onThisGround = ask(plant, block.defaultBlockState());
            if (onThisGround == SurvivalAnswer.SURVIVES) {
                return SurvivalAnswer.SURVIVES;
            }
            if (onThisGround == SurvivalAnswer.UNANSWERED) {
                onEveryGround = SurvivalAnswer.UNANSWERED;
            }
        }
        return onEveryGround;
    }

    private SurvivalAnswer ask(BlockState plant, BlockState ground) {
        try {
            return plant.canSurvive(levelAround(plant, ground), PLANT_POS) ? SurvivalAnswer.SURVIVES : SurvivalAnswer.FAILS;
        } catch (RuntimeException e) {
            warnOncePerPlant(plant, ground, e);
            return SurvivalAnswer.UNANSWERED;
        }
    }

    // A custom block whose rule throws would otherwise warn for every state and ground it meets.
    private void warnOncePerPlant(BlockState plant, BlockState ground, RuntimeException e) {
        if (!plantsWarnedAbout.add(plant.getBlock())) {
            return;
        }
        LOG.log(Level.WARNING, "Could not ask whether " + plant + " survives on " + ground
                + ", the built-in placement table decides instead; later failures of " + plant.getBlock()
                + " are not logged", e);
    }

    // A proxy, since LevelReader gains abstract methods with every release and loaders add their own.
    private LevelReader levelAround(BlockState plant, BlockState ground) {
        InvocationHandler answers = (proxy, method, args) -> answer(proxy, method, args, plant, ground);
        return (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(), new Class<?>[]{LevelReader.class}, answers);
    }

    private Object answer(Object proxy, Method method, Object[] args, BlockState plant, BlockState ground) throws Throwable {
        switch (method.getName()) {
            case "getBlockState", "getBlockStateIfLoaded" -> {
                return stateAt((BlockPos) args[0], plant, ground);
            }
            case "getFluidState", "getFluidIfLoaded" -> {
                return stateAt((BlockPos) args[0], plant, ground).getFluidState();
            }
            case "getRawBrightness", "getMaxLocalRawBrightness", "getBrightness" -> {
                return LIGHT_EVERY_PLANT_ACCEPTS;
            }
            case "getBlockEntity" -> {
                return null;
            }
            // Purpur's rules for snow and cactus read their settings from the border's world, and skip them without one.
            case "getWorldBorder" -> {
                return new WorldBorder();
            }
            case "getMinY", "getMinBuildHeight" -> {
                return MIN_BUILD_Y;
            }
            case "getHeight" -> {
                if (args == null) {
                    return BUILD_HEIGHT;
                }
            }
            case "isClientSide" -> {
                return false;
            }
            case "hashCode" -> {
                return System.identityHashCode(proxy);
            }
            case "equals" -> {
                return proxy == args[0];
            }
            case "toString" -> {
                return "ground survival level";
            }
            default -> {
            }
        }

        if (method.isDefault()) {
            return InvocationHandler.invokeDefault(proxy, method, args);
        }
        throw new IllegalStateException("Ground survival level can't answer " + method.getName());
    }

    // Water beside the ground for sugar cane and air beside the plant for cactus, so only the ground can refuse.
    private BlockState stateAt(BlockPos pos, BlockState plant, BlockState ground) {
        if (pos.equals(PLANT_POS)) {
            return plant;
        }
        if (pos.equals(GROUND_POS)) {
            return ground;
        }
        return pos.getY() == GROUND_POS.getY() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }
}
