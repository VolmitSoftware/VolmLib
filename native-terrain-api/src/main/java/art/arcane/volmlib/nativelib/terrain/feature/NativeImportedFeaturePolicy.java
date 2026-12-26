package art.arcane.volmlib.nativelib.terrain.feature;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.NativeBlockPositionPredicate;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import java.util.List;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import java.util.function.IntPredicate;

public interface NativeImportedFeaturePolicy<D> {
    D dimension();
    int runtimeId();
    String dimensionKey();
    NativeImportedFeatureControl control();
    Set<String> visibleBiomeKeys();
    List<DerivativeGroup> customBiomeDerivatives();
    /** How features go into the chunk. */
    Placement placement(int chunkX, int chunkZ);
    NativeBlockChangeSet trackedBlockPositions(NativeBlockChangeSet.Bounds bounds);
    void invalidateBlockChanges(NativeBlockChangeSet changes);
    /** The land that these features keep out of, or null when the world has none. */
    NativeLandPolicy<D> land();
    void info(String message);
    void warn(String message);
    void error(String message, Throwable cause);

    record DerivativeGroup(String source, String derivativeKey, List<String> customKeys) {
    }

    /** @param runsStep whether a generation step, by its ordinal, places anything in the chunk */
    record Placement(boolean guarded, boolean stacked, IntBinaryOperator surfaceFirstFreeY,
                     IntBinaryOperator floorFirstFreeY, NativeBlockPositionPredicate protectedPosition,
                     NativeBlockPositionPredicate acceptedBiomePosition, IntPredicate runsStep) {
    }

}
