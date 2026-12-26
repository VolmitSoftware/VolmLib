package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.ModdedNativeStructureWorldgenAccess;
import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

final class NativeLandWorld extends NativeLandView {
    NativeLandWorld(NativeLandFrame frame, boolean rigid) {
        super(frame, rigid);
    }

    @Override
    public BiomeManager getBiomeManager() {
        return new BiomeManager(this::getNoiseBiome, BiomeManager.obfuscateSeed(getSeed()));
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return getLevel().getShade(direction, shade);
    }

    static LevelChunkSection emptySection(WorldGenLevel world) {
        return new LevelChunkSection(world.registryAccess().registryOrThrow(Registries.BIOME));
    }

    /** The world without the blocks that nothing may change, which also notes what changes. */
    static WorldGenLevel guarded(WorldGenLevel world, ChunkPos center, NativeImportedFeaturePolicy.Placement placement, NativeBlockChangeSet changes) {
        return ModdedNativeStructureWorldgenAccess.create(world, center,
                (x, z) -> world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), (x, z) -> world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z),
                false, placement.guarded(),
                position -> placement.guarded() && placement.protectedPosition().test(position.getX(), position.getY(), position.getZ()), changes);
    }

    /** What the server does after the features of a chunk. Without Paper this is nothing. */
    static void finish(NativeLandView view, ChunkPos center) {
    }
}
