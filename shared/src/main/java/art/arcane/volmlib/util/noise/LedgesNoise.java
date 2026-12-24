package art.arcane.volmlib.util.noise;

/** Stacked slabs with cut-out edges: level tops, sudden drops, and overhangs in volumes. */
public final class LedgesNoise extends PatternNoise {
    private static final int SLABS = 4;
    private static final double EDGE = 0.1D;

    private final long seed;

    public LedgesNoise(long seed) {
        this.seed = LandShapes.mix(seed);
    }

    @Override
    protected double sample(double x, double z) {
        double height = 0D;
        for (int slab = 0; slab < SLABS; slab++) {
            double scale = 0.6D + 0.17D * slab;
            double cover = LandShapes.ease((LandShapes.simplex(seed + slab, x * scale, z * scale) - 0.1D * slab + 0.05D) / EDGE);
            double level = (slab + 1D) / SLABS;
            height = height * (1D - cover) + level * cover;
        }
        return height;
    }

    @Override
    protected double sample(double x, double y, double z) {
        double layer = y * 1.9D + 0.25D * LandShapes.simplex(seed, x * 0.8D, z * 0.8D);
        double index = Math.floor(layer);
        double place = layer - index;
        double outline = LandShapes.simplex(LandShapes.hash(seed, (long) index, 0L, 0L), x * 0.8D, z * 0.8D);
        return LandShapes.clamp(0.5D + 1.3D * outline) * LandShapes.ease(place * (1D - place) * 6D);
    }
}
