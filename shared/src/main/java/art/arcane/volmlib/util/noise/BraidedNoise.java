package art.arcane.volmlib.util.noise;

/** A level plain with shallow channels that split and join again around islands, all running one way. */
public final class BraidedNoise extends PatternNoise {
    private final long wide;
    private final long narrow;
    private final double headingX;
    private final double headingZ;

    public BraidedNoise(long seed) {
        wide = LandShapes.mix(seed + 1L);
        narrow = LandShapes.mix(seed + 2L);
        headingX = LandShapes.headingX(wide);
        headingZ = LandShapes.headingZ(wide);
    }

    @Override
    protected double sample(double x, double z) {
        double along = (x * headingX + z * headingZ) * 0.42D;
        double across = (z * headingX - x * headingZ) * 1.25D;
        long pair = LandShapes.simplexPair(wide, narrow, along, across);
        double main = LandShapes.ease((Math.abs(LandShapes.first(pair)) - 0.09D) / 0.13D);
        double side = 0.3D + 0.7D * LandShapes.ease((Math.abs(LandShapes.second(pair)) - 0.05D) / 0.12D);
        return Math.min(main, side);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
