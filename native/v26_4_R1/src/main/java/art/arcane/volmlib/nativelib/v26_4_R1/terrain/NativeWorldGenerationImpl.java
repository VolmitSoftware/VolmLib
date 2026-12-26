package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeChunkGenerator;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureStateLifecycle;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureFrequencyFilter;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeWorldLifecycle;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.chunk.ChunkGenerator;
import art.arcane.volmlib.nativelib.terrain.NativeWorldGeneration;
import art.arcane.volmlib.nativelib.common.terrain.NativeGeneratorChain;
import art.arcane.volmlib.nativelib.terrain.NativeBukkitGeneratorContext;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationRoute;
import art.arcane.volmlib.nativelib.terrain.NativeWorldLifecyclePolicy;
import art.arcane.volmlib.nativelib.terrain.NativeWorldLifecycleFactory;
import art.arcane.volmlib.nativelib.terrain.structure.StructureStartPlan;
import art.arcane.volmlib.nativelib.terrain.structure.StructureOwnershipRecordView;

public final class NativeWorldGenerationImpl implements NativeWorldGeneration {
    public <C, D, P extends StructureStartPlan, O extends StructureOwnershipRecordView<O>, R extends NativeGenerationRoute>
    void inject(World world, NativeBukkitGeneratorContext<C, D, P, O, R> context) throws NoSuchFieldException, IllegalAccessException {
        ServerLevel level = ((CraftWorld) world).getHandle();

        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        Field worldGenContextField = getField(chunkMap.getClass(), WorldGenContext.class);
        worldGenContextField.setAccessible(true);
        WorldGenContext worldGenContext = (WorldGenContext) worldGenContextField.get(chunkMap);

        NativeChunkGenerator<C, D, P, O, R> nativeGenerator = new NativeChunkGenerator<>(new NativeChunkGenerator.Configuration<>(worldGenContext.generator(), world,
                context));
        WorldGenContext newContext = new WorldGenContext(
                worldGenContext.level(), nativeGenerator,
                worldGenContext.structureManager(), worldGenContext.lightEngine(), worldGenContext.mainThreadExecutor(), worldGenContext.unsavedListener());

        worldGenContextField.set(chunkMap, newContext);
        ChunkGenerator activeGenerator = level.getChunkSource().getGenerator();
        if (activeGenerator != nativeGenerator) {
            throw new IllegalStateException("Native generator injection did not become the active Paper chunk generator; active="
                    + activeGenerator.getClass().getName());
        }
        retargetStructureCheck(level, nativeGenerator);
    }

    @Override
    public void prepareStructures(StructureStateRequest request) throws NoSuchFieldException, IllegalAccessException {
        World world = request.world();
        ServerLevel level = ((CraftWorld) world).getHandle();
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        ChunkGeneratorStructureState currentState = level.getChunkSource().getGeneratorState();
        ChunkGenerator generator = structureGenerator(level);
        ChunkGeneratorStructureState preparedState = createStructureState(level, generator, currentState);
        Registry<StructureSet> structureSetRegistry =
                level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
        List<Holder<StructureSet>> structureSets = NativeStructureFrequencyFilter.scale(
                preparedState.possibleStructureSets(),
                request.control(),
                NativeStructureFrequencyFilter.keyIndex(
                        structureSetRegistry.listElements().toList()));

        Field possibleSetsField = getField(preparedState.getClass(), List.class);
        possibleSetsField.setAccessible(true);
        possibleSetsField.set(preparedState, structureSets);

        Field stateField = getField(chunkMap.getClass(), ChunkGeneratorStructureState.class);
        stateField.setAccessible(true);
        boolean studioBootstrap = request.mode() == StructureStateMode.RETAINED;
        if (studioBootstrap) {
            NativeChunkGenerator<?, ?, ?, ?, ?> nativeGenerator = requireNativeGenerator(generator);
            nativeGenerator.structureStateLifecycle().retainState(level, chunkMap, preparedState);
            try {
                stateField.set(chunkMap, preparedState);
            } catch (IllegalAccessException | RuntimeException | Error failure) {
                nativeGenerator.structureStateLifecycle().abandonRetainedState();
                throw failure;
            }
        } else {
            initializeAndPublishStructureState(
                    generator,
                    preparedState,
                    () -> stateField.set(chunkMap, preparedState));
        }
    }

    @Override
    public CompletableFuture<Void> completeBootstrap(World world) throws NoSuchFieldException, IllegalAccessException {
        ServerLevel level = ((CraftWorld) world).getHandle();
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        NativeChunkGenerator<?, ?, ?, ?, ?> generator = requireNativeGenerator(structureGenerator(level));
        NativeStructureStateLifecycle.RetainedState retained =
                generator.structureStateLifecycle().retainedState(level, chunkMap);
        if (retained == null) {
            return CompletableFuture.completedFuture(null);
        }
        return generator.structureStateLifecycle().activateRetainedState(retained);
    }

    @Override
    public void abandonBootstrap(World world) {
        ServerLevel level = ((CraftWorld) world).getHandle();
        ChunkGenerator generator = structureGenerator(level);
        if (generator instanceof NativeChunkGenerator<?, ?, ?, ?, ?> nativeGenerator) {
            nativeGenerator.structureStateLifecycle().abandonRetainedState();
        }
    }

    static ChunkGeneratorStructureState createStructureState(
            ServerLevel level,
            ChunkGenerator generator,
            ChunkGeneratorStructureState currentState
    ) {
        var sets = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
        var random = currentState.randomState();
        long seed = currentState.getLevelSeed();
        try {
            ServerLevel.class.getMethod("paperConfig");
        } catch (NoSuchMethodException plainBukkit) {
            // CraftBukkit has the method of the game, Spigot adds its world configuration and Paper another one.
            try {
                for (Method create : ChunkGenerator.class.getMethods()) {
                    if (create.getName().equals("createState")) {
                        return (ChunkGeneratorStructureState) (create.getParameterCount() == 3
                                ? create.invoke(generator, sets, random, seed)
                                : create.invoke(generator, sets, random, seed, Level.class.getField("spigotConfig").get(level)));
                    }
                }
                throw new NoSuchMethodException("ChunkGenerator.createState");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot create the structure state of this server", failure);
            }
        }
        return generator.createState(sets, random, seed, level.paperConfig());
    }

    private void initializeAndPublishStructureState(
            ChunkGenerator generator,
            ChunkGeneratorStructureState structureState,
            NativeStructureStateLifecycle.StructureStatePublisher publisher
    ) throws IllegalAccessException {
        if (generator instanceof NativeChunkGenerator<?, ?, ?, ?, ?> nativeGenerator) {
            nativeGenerator.structureStateLifecycle().initializeAndPublishStructureState(structureState, publisher);
            return;
        }
        structureState.ensureStructuresGenerated();
        publisher.publish();
    }

    private static ChunkGenerator structureGenerator(ServerLevel level) {
        ChunkGenerator active = level.getChunkSource().getGenerator();
        NativeChunkGenerator<?, ?, ?, ?, ?> nativeGenerator = NativeGeneratorChain.find(active, NativeChunkGenerator.class);
        return nativeGenerator == null ? active : nativeGenerator;
    }

    private NativeChunkGenerator<?, ?, ?, ?, ?> requireNativeGenerator(
            ChunkGenerator generator
    ) {
        if (generator instanceof NativeChunkGenerator<?, ?, ?, ?, ?> nativeGenerator) {
            return nativeGenerator;
        }
        throw new IllegalStateException("Studio native structure state is not owned by the active native generator.");
    }

    private static void retargetStructureCheck(ServerLevel level, NativeChunkGenerator<?, ?, ?, ?, ?> generator) throws NoSuchFieldException, IllegalAccessException {
        Field structureCheckField = getField(level.getClass(), StructureCheck.class);
        structureCheckField.setAccessible(true);
        Object structureCheck = structureCheckField.get(level);
        if (structureCheck == null) {
            return;
        }
        Field generatorField = getField(structureCheck.getClass(), ChunkGenerator.class);
        generatorField.setAccessible(true);
        generatorField.set(structureCheck, generator);
        Field biomeSourceField = getField(structureCheck.getClass(), BiomeSource.class);
        biomeSourceField.setAccessible(true);
        biomeSourceField.set(structureCheck, generator.getBiomeSource());
    }

    private static Field getField(Class<?> clazz, Class<?> fieldType) throws NoSuchFieldException {
        try {
            for (Field f : clazz.getDeclaredFields()) {
                if (f.getType().equals(fieldType))
                    return f;
            }
            throw new NoSuchFieldException(fieldType.getName());
        } catch (NoSuchFieldException var4) {
            Class<?> superClass = clazz.getSuperclass();
            if (superClass == null) {
                throw var4;
            } else {
                return getField(superClass, fieldType);
            }
        }
    }

    @Override
    public void attachOverworldSpawners(World world) throws NoSuchFieldException, IllegalAccessException {
        ServerLevel level = ((CraftWorld) world).getHandle();
        Field customSpawners = ServerLevel.class.getDeclaredField("customSpawners");
        customSpawners.setAccessible(true);
        if (!((List<?>) customSpawners.get(level)).isEmpty()) {
            return;
        }
        List<CustomSpawner> spawners = List.of(new PhantomSpawner(), new PatrolSpawner(), new CatSpawner(),
                new VillageSiege(), new WanderingTraderSpawner(level.getDataStorage()));
        customSpawners.set(level, spawners);
    }

    @Override
    public Dimension dimension(World world) {
        ServerLevel level = ((CraftWorld) world).getHandle();
        DimensionType type = level.dimensionType();
        String key = level.dimensionTypeRegistration().unwrapKey().map(value -> value.identifier().toString()).orElse("<unregistered>");
        return new Dimension(key, type.minY(), type.height(), type.logicalHeight(), level.getMinY(), level.getHeight());
    }

    @Override
    public NativeWorldLifecycleFactory.Controller lifecycle(NativeWorldLifecyclePolicy policy) {
        return new NativeWorldLifecycle(policy, NativeChunkGenerator.class.getName());
    }

    @Override
    public boolean missingDimensionTypes(List<NamespacedKey> keys) {
        Registry<DimensionType> types = ((CraftServer) Bukkit.getServer()).getServer().registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE);
        for (NamespacedKey key : keys) {
            if (!types.containsKey(Identifier.fromNamespaceAndPath(key.getNamespace(), key.getKey()))) { return true; }
        }
        return false;
    }
}
