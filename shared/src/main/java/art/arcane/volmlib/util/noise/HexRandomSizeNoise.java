package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;

public final class HexRandomSizeNoise extends NestedHexagonNoise {
    private static final double SCALE = 0.3D;

    private final long sizes;

    public HexRandomSizeNoise(long seed) {
        super(new RNG(seed).nextParallelRNG(221L), 0.3D);
        sizes = LandShapes.mix(seed);
    }

    @Override
    protected double detail(double centerX, double centerZ) {
        return 0.62D + 0.9D * LandShapes.simplex(sizes, centerX * SCALE, centerZ * SCALE);
    }

    @Override
    protected boolean divides(int level, double detail, double random) {
        return random < detail - level * 0.35D;
    }
}
