package art.arcane.volmlib.util.noise;

/** Six turned grids of stretched, evenly colored blocks laid over each other like tinted glass. */
public final class ShardsNoise extends PatternNoise {
    private static final double[] COS = {0.9962D, 0.9397D, 0.8192D, 0.6428D, 0.4226D, 0.1736D};
    private static final double[] SIN = {0.0872D, 0.342D, 0.5736D, 0.766D, 0.9063D, 0.9848D};
    private static final double LENGTH = 0.8D;
    private static final double WIDTH = 1.5D;
    private static final double CONTRAST = 1.7D;

    private final long seed;

    public ShardsNoise(long seed) {
        this.seed = LandShapes.mix(seed);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double sum = 0D;
        for (int grid = 0; grid < COS.length; grid++) {
            double along = (x * COS[grid] + z * SIN[grid] + y * 0.6D) * LENGTH;
            double across = (z * COS[grid] - x * SIN[grid] - y * 0.5D) * WIDTH;
            long hash = LandShapes.hash(seed + grid, (long) Math.floor(along), (long) Math.floor(y + grid * 0.17D), (long) Math.floor(across));
            sum += LandShapes.unit16(hash, 0);
        }
        return Math.max(0D, Math.min(1D, (sum / COS.length - 0.5D) * CONTRAST + 0.5D));
    }
}
