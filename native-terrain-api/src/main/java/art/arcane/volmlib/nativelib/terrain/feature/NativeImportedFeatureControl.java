package art.arcane.volmlib.nativelib.terrain.feature;

import java.util.Set;

/** What a dimension lets through of the placed features that its biomes declare. */
public interface NativeImportedFeatureControl {
    /** Whether the dimension can place features at all. */
    boolean shouldGenerateFeatures();

    /** @param featureKey null for a feature that a biome holds in place instead of naming it */
    boolean shouldGenerate(String featureKey, int step);

    /** Whether {@link #shouldGenerateInBiome} can refuse anything. A refused feature also leaves the generation order. */
    default boolean narrowsBiomes() {
        return false;
    }

    default boolean shouldGenerateInBiome(String biomeKey, Set<String> biomeTags, String featureKey) {
        return true;
    }
}
