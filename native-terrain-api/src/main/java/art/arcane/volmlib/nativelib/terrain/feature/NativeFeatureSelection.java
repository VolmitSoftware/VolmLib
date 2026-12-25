package art.arcane.volmlib.nativelib.terrain.feature;

import java.util.BitSet;
import java.util.List;
import java.util.function.Function;

/** The features a dimension places, by step and by position in the generation order. Decided once per table. */
public final class NativeFeatureSelection {
    private final BitSet[] placed;
    private final int size;

    private NativeFeatureSelection(BitSet[] placed) {
        this.placed = placed;
        int count = 0;
        for (BitSet step : placed) {
            count += step.cardinality();
        }
        size = count;
    }

    /** @param key the registry key of a feature, or null when it has none */
    public static <F> NativeFeatureSelection of(NativeImportedFeatureControl control, List<List<F>> steps, Function<F, String> key) {
        BitSet[] placed = new BitSet[steps.size()];
        for (int step = 0; step < placed.length; step++) {
            List<F> features = steps.get(step);
            placed[step] = new BitSet(features.size());
            for (int index = 0; index < features.size(); index++) {
                placed[step].set(index, control.shouldGenerate(key.apply(features.get(index)), step));
            }
        }
        return new NativeFeatureSelection(placed);
    }

    public int size() {
        return size;
    }

    public boolean places(int step) {
        return !placed[step].isEmpty();
    }

    public boolean places(int step, int feature) {
        return placed[step].get(feature);
    }
}
