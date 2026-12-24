package art.arcane.volmlib.util.noise;

/** Six-sided basalt columns with flat tops that climb in steps along a slow slope. */
public final class ColumnsNoise extends PatternNoise {
    private static final double SIZE = 9D;
    private static final double ROOT_THREE = 1.7320508075688772D;
    private static final double STEPS = 9D;

    private final long seed;

    public ColumnsNoise(long seed) {
        this.seed = LandShapes.mix(seed);
    }

    @Override
    protected double sample(double x, double z) {
        double px = x * SIZE;
        double pz = z * SIZE / ROOT_THREE;
        double evenX = Math.floor(px + 0.5D);
        double evenZ = Math.floor(pz + 0.5D);
        double oddX = Math.floor(px) + 0.5D;
        double oddZ = Math.floor(pz) + 0.5D;
        double evenDistance = (px - evenX) * (px - evenX) + 3D * (pz - evenZ) * (pz - evenZ);
        double oddDistance = (px - oddX) * (px - oddX) + 3D * (pz - oddZ) * (pz - oddZ);
        boolean even = evenDistance < oddDistance;
        double centreX = even ? evenX : oddX;
        double centreZ = even ? evenZ : oddZ;
        double slope = LandShapes.simplex(seed, centreX / SIZE * 0.8D, centreZ * ROOT_THREE / SIZE * 0.8D);
        double own = LandShapes.unit8(LandShapes.hash(seed, (long) (centreX * 2D), 0L, (long) (centreZ * 2D)), 0) - 0.5D;
        return Math.floor(LandShapes.clamp(0.5D + 0.56D * slope + 0.17D * own) * (STEPS - 0.001D)) / (STEPS - 1D);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
