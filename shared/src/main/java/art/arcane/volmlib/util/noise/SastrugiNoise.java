package art.arcane.volmlib.util.noise;

/** Fine wind-cut ridges: narrow, slanted to one side and drawn out along the wind. */
public final class SastrugiNoise extends PatternNoise {
    private final long broad;
    private final long fine;
    private final double headingX;
    private final double headingZ;

    public SastrugiNoise(long seed) {
        broad = LandShapes.mix(seed + 1L);
        fine = LandShapes.mix(seed + 2L);
        headingX = LandShapes.headingX(broad);
        headingZ = LandShapes.headingZ(broad);
    }

    @Override
    protected double sample(double x, double z) {
        double along = x * headingX + z * headingZ;
        double across = z * headingX - x * headingZ;
        double swell = LandShapes.simplex(broad, along * 0.9D, across * 2.2D);
        double lean = across * 5.6D + swell * 0.9D;
        double cut = LandShapes.simplex(fine, along * 1.7D, lean + 0.35D * Math.abs(swell));
        double ridge = 1D - Math.abs(cut);
        return LandShapes.clamp(ridge * ridge * (0.72D + 0.3D * swell) + 0.12D + 0.14D * swell);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
