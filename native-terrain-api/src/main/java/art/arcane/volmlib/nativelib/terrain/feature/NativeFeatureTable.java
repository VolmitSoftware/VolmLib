package art.arcane.volmlib.nativelib.terrain.feature;

public interface NativeFeatureTable {
    long generation();
    int biomeCount();
    int stepCount();
    int derivativeCount();
    /** The features this table places. Zero means that no chunk needs the feature pass. */
    int featureCount();
}
