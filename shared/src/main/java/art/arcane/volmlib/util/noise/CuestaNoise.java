package art.arcane.volmlib.util.noise;

/** One-sided hills that all face one way: a long back slope, a steep front, gaps where a ridge dies out. */
public final class CuestaNoise extends PatternNoise {
    private static final double CREST = 0.8D;

    private final long seed;
    private final long bend;
    private final long bendSide;
    private final double headingX;
    private final double headingZ;

    public CuestaNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        bend = LandShapes.mix(seed + 1L);
        bendSide = LandShapes.mix(seed + 2L);
        headingX = LandShapes.headingX(this.seed);
        headingZ = LandShapes.headingZ(this.seed);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(bend, bendSide, x * 0.7D, z * 0.7D);
        double across = (x * headingX + z * headingZ) * 0.8D + LandShapes.first(warp) * 0.34D;
        double along = z * headingX - x * headingZ + LandShapes.second(warp) * 0.3D;
        double ridge = Math.floor(across);
        double place = across - ridge;
        double height = LandShapes.clamp(0.52D + 0.75D * LandShapes.simplex(seed, along * 0.45D, ridge * 5.3D));
        double back = place / CREST;
        double profile = place < CREST ? back * (0.45D + 0.55D * back) : 1D - LandShapes.ease((place - CREST) / (1D - CREST));
        return height * profile;
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
