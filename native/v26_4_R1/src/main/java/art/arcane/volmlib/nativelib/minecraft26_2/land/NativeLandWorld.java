package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureWorldgenAccess;
import ca.spottedleaf.moonrise.common.PlatformHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.event.entity.CreatureSpawnEvent;

final class NativeLandWorld extends NativeLandView {
    private static final boolean IS_PAPER = isPaper();

    private final WorldGenLevel world;

    NativeLandWorld(NativeLandFrame frame, boolean rigid) {
        super(frame, rigid);
        this.world = frame.world();
    }

    @Override
    public boolean addFreshEntity(Entity entity, CreatureSpawnEvent.SpawnReason reason) {
        return addMoved(entity, moved -> world.addFreshEntity(moved, reason));
    }

    static LevelChunkSection emptySection(WorldGenLevel world) {
        return new LevelChunkSection(PalettedContainerFactory.create(world.registryAccess()));
    }

    /** The world without the blocks that nothing may change, which also notes what changes. */
    static WorldGenLevel guarded(WorldGenLevel world, ChunkPos center, NativeImportedFeaturePolicy.Placement placement, NativeBlockChangeSet changes) {
        return NativeStructureWorldgenAccess.create(world, center,
                (x, z) -> world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), (x, z) -> world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z),
                false, placement.guarded(),
                position -> placement.guarded() && placement.protectedPosition().test(position.getX(), position.getY(), position.getZ()), changes);
    }

    /** Paper alone brings the snow that trees of a neighbour kept off the ground, after the features of each chunk (MC-119599). */
    static void finish(NativeLandView view, ChunkPos center) {
        if (!IS_PAPER || !PaperSnow.isFixed(view.getLevel())) {
            return;
        }
        for (int chunkZ = center.z() - 1; chunkZ <= center.z() + 1; chunkZ++) {
            for (int chunkX = center.x() - 1; chunkX <= center.x() + 1; chunkX++) {
                boolean own = chunkX == center.x() && chunkZ == center.z();
                if (view.getChunk(chunkX, chunkZ) instanceof NativeLandChunk chunk
                        && chunk.world() instanceof ProtoChunk proto && !(proto instanceof ImposterProtoChunk) && !proto.isUpgrading()
                        && (own || !proto.getPersistedStatus().isBefore(ChunkStatus.FEATURES))) {
                    snow(view, chunk.getPos());
                }
            }
        }
    }

    private static boolean isPaper() {
        try {
            Class.forName("ca.spottedleaf.moonrise.common.PlatformHooks", false, ServerLevel.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException craftBukkit) {
            return false;
        }
    }

    private static void snow(NativeLandView view, ChunkPos chunk) {
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int column = 0; column < 256; column++) {
            int x = chunk.getMinBlockX() + (column & 15);
            int z = chunk.getMinBlockZ() + (column >> 4);
            int ground = view.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (view.getBiome(position.set(x, ground, z)).value().getPrecipitationAt(position, view.getSeaLevel()) == Biome.Precipitation.SNOW) {
                snow(view, position, view.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
            }
        }
    }

    private static void snow(NativeLandView view, BlockPos.MutableBlockPos position, int top) {
        BlockState snow = Blocks.SNOW.defaultBlockState();
        boolean lowest = true;
        for (int y = position.getY(); y <= top; y++) {
            position.setY(y);
            if (!view.getBlockState(position).isAir() || !snow.canSurvive(view, position)) {
                continue;
            }
            view.setBlock(position, snow, Block.UPDATE_CLIENTS);
            if (!lowest) {
                continue;
            }
            lowest = false;
            BlockPos below = position.below();
            BlockState ground = view.getBlockState(below);
            if (ground.hasProperty(SnowyBlock.SNOWY)) {
                view.setBlock(below, ground.setValue(SnowyBlock.SNOWY, true), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Apart, because CraftBukkit has no such class. */
    private static final class PaperSnow {
        private static boolean isFixed(ServerLevel level) {
            return PlatformHooks.get().configFixMC119599(level);
        }
    }
}
