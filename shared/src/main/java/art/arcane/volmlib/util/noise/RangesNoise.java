package art.arcane.volmlib.util.noise;

/** Long joined mountain chains with passes, rough only where they rise, and level ground between them. */
public final class RangesNoise extends PatternNoise {
    private static final double HALF_WIDTH = 0.42D;

    private final long seed;
    private final long chain;
    private final long pass;

    public RangesNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        chain = LandShapes.mix(seed + 1L);
        pass = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long pair = LandShapes.simplexPair(chain, pass, x * 0.34D, z * 0.34D);
        double rise = 1D - Math.abs(LandShapes.first(pair)) / HALF_WIDTH;
        if (rise <= 0D) {
            return 0D;
        }
        double height = LandShapes.clamp(0.72D + 0.8D * LandShapes.second(pair));
        double spur = 1D - Math.abs(LandShapes.simplex(seed, x * 1.15D, z * 1.15D));
        double crag = 1D - Math.abs(LandShapes.simplex(seed + 1L, x * 2.6D, z * 2.6D));
        double rough = 0.68D * spur * spur + 0.32D * crag * crag * spur;
        double body = rise * (0.55D + 0.45D * rise);
        return LandShapes.clamp(body * (0.25D + 0.75D * height) * (0.45D + 0.85D * rough));
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
