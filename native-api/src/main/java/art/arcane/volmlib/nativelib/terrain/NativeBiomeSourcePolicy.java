package art.arcane.volmlib.nativelib.terrain;

import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;

public interface NativeBiomeSourcePolicy<H> {
    Set<H> possibleBiomes();

    Set<H> possibleStructureBiomes();

    H getNoiseBiome(int x, int y, int z);

    H getVisibleNoiseBiome(int x, int y, int z);

    H getVisibleSurfaceBiome(int blockX, int blockZ);

    H getVanillaSpawnBiome(H biome);

    H getRetainedVanillaSpawnBiome(String derivativeKey);

    void prepareVisibleBiomeBatch();

    VisibleResolver<H> visibleResolver();

    /**
     * Optional batch of mixed biome interpolation cells. Each consecutive x,y,z triple
     * gives a lower corner in quart coordinates. Write 64 corner selections per cell
     * at x * 16 + z * 4 + y. Corner bits are X=4, Y=2, Z=1. Use 8 to request an
     * individual double-precision comparison. False leaves the entire batch to the game adapter.
     * Neither array may be retained after return.
     */
    default boolean selectBiomeCorners(long zoomSeed, int[] cells, int count, byte[] choices) {
        return false;
    }

    BiomeLocation<H> findBiomeHorizontal(HorizontalQuery<H> query);

    BiomeLocation<H> findClosestBiome3d(ClosestQuery<H> query);

    Set<H> getBiomesWithin(NearbyQuery<H> query);

    record BiomeLocation<H>(int x, int y, int z, H biome) {
    }

    record HorizontalQuery<H>(int x, int y, int z, int radius, Predicate<H> allowed,
                              IntUnaryOperator random, Supplier<BiomeLocation<H>> fallback) {
    }

    record ClosestQuery<H>(Predicate<H> allowed, ClosestSearch<H> search) {
    }

    record NearbyQuery<H>(int x, int y, int z, int radius, Supplier<Set<H>> fallback) {
    }

    @FunctionalInterface
    interface ClosestSearch<H> {
        BiomeLocation<H> search(Set<H> candidates, ColumnResolver<H> resolver);
    }

    @FunctionalInterface
    interface ColumnResolver<H> {
        Column<H> resolve(int blockX, int blockZ);
    }

    @FunctionalInterface
    interface Column<H> {
        H sample(int blockY);
    }
    @FunctionalInterface
    interface VisibleResolver<H> {
        H biome(int quartX, int quartY, int quartZ);
    }

}
