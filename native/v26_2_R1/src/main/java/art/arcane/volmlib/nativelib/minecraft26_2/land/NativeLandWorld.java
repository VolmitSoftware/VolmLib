package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;
import art.arcane.volmlib.nativelib.v26_2_R1.terrain.NativeStructureWorldgenAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.event.entity.CreatureSpawnEvent;

final class NativeLandWorld extends NativeLandView {
    private final WorldGenLevel world;

    NativeLandWorld(NativeLandFrame frame, boolean rigid) {
        super(frame, rigid);
        this.world = frame.world();
    }

    @Override
    public BiomeManager getBiomeManager() {
        return new BiomeManager(this::getNoiseBiome, BiomeManager.obfuscateSeed(getSeed()));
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

    /** What Paper does after the features of a chunk, which in this version is nothing. */
    static void finish(NativeLandView view, ChunkPos center) {
    }
}
