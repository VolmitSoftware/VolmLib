package art.arcane.volmlib.util.noise;

/** Level blocks shifted up and down against each other along long straight breaks. */
public final class FaultsNoise extends PatternNoise {
    private static final double SCARP = 0.07D;

    private final long first;
    private final long second;
    private final long third;

    public FaultsNoise(long seed) {
        first = LandShapes.mix(seed + 1L);
        second = LandShapes.mix(seed + 2L);
        third = LandShapes.mix(seed + 3L);
    }

    @Override
    protected double sample(double x, double z) {
        return 0.46D * shift(first, (x * 0.96D + z * 0.28D) * 0.62D)
                + 0.32D * shift(second, (z * 0.8D - x * 0.6D) * 0.8D)
                + 0.22D * shift(third, (x - z * 0.8D) * 1.15D);
    }

    private static double shift(long seed, double position) {
        double block = Math.floor(position);
        long key = (long) block;
        long hash = LandShapes.hash(seed, key, 0L, 0L);
        double beyond = (position - block - 0.12D - 0.76D * LandShapes.unit8(hash, 0)) / SCARP + 0.5D;
        double side = LandShapes.ease(beyond);
        double near = LandShapes.unit16(hash, 16);
        double far = LandShapes.unit16(LandShapes.hash(seed, key + 1L, 0L, 0L), 16);
        return side == 0D ? near : side == 1D ? far : near + (far - near) * side;
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
