package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;

public final class HexJamesNoise extends NestedHexagonNoise {
    private static final double CONTINUE = 0.54D;

    public HexJamesNoise(long seed) {
        super(new RNG(seed).nextParallelRNG(877L), 0.18D);
    }

    @Override
    protected double detail(double centerX, double centerZ) {
        return 0D;
    }

    @Override
    protected boolean divides(int level, double detail, double random) {
        return level == 0 || random < CONTINUE;
    }
}
