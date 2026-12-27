package art.arcane.volmlib.nativelib.terrain.structure;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.NativeBlockPositionPredicate;
import art.arcane.volmlib.nativelib.terrain.NativeBlockState;
import art.arcane.volmlib.util.math.RNG;
import java.util.function.Function;
import art.arcane.volmlib.nativelib.terrain.StructureLocateProbe;
import java.util.Set;
import java.util.function.IntBinaryOperator;

public interface StructureStagePolicy<C, P extends StructureStartPlan, O extends StructureOwnershipRecordView<O>> {
    C current();
    StructureReferencePolicy<P, O> structurePolicy(C context);
    boolean hasPlacement(C context, String key);
    <S> StructureLocateSearchAccess<S, O> locateSearch(C context, LocateRequest<S, O> request);
    /** The nearest structure of the generator's own that stands in for one that is searched; null when there is none. Loads no chunk. */
    StandIn nearestStandIn(C context, StandInRequest request);
    int locatorY(O ownership);
    StructurePlacementDecision restoredDecision(O ownership);
    boolean allowsFootprint(C context, Footprint footprint);
    boolean allowsChunkWrite(C context, int chunkX, int chunkZ);
    boolean historicalStructure(C context, long activation);
    boolean stacked(C context);
    NativeBlockPositionPredicate protectedPositions(C context);
    NativeBlockChangeSet trackBlockChanges(C context, NativeBlockChangeSet.Bounds bounds);
    void invalidateBlockChanges(C context, NativeBlockChangeSet changes);
    IntBinaryOperator surfaceHeight(C context);
    StructureSeaSurface seaSurface(C context);
    StructureWater water(C context);
    StructureStrata strata(C context);
    IntBinaryOperator worldgenHeight(C context, int runtimeMinY, boolean floor);
    NativeBlockState paletteBlock(StructurePalette palette, RNG rng, int x, int y, int z);
    String generationLabel(String structureId);
    public record Footprint(int minX, int minZ, int maxX, int maxZ) {
    }

    public record LocateRequest<S, O>(String key, int x, int z, int radius,
                                      StructureLocateProbe<S> probe, Function<S, O> ownership) {
    }

    /**
     * @param keys       the registered structures that are searched
     * @param radius     in cells of the grid a structure starts on, as Minecraft counts it
     * @param unexplored whether the answer has to be one that no earlier search of this kind has led to
     * @param nearerThan the squared horizontal distance in blocks of the nearest one that is known already
     */
    public record StandInRequest(Set<String> keys, int x, int z, int radius, boolean unexplored, long nearerThan) {
    }

    /**
     * @param key the registered structure it stands in for
     */
    public record StandIn(String key, int x, int y, int z) {
    }

}
