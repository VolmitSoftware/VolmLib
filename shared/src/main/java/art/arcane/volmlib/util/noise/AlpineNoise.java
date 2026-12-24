package art.arcane.volmlib.util.noise;

/** Hybrid multifractal: every octave of ridges is weighted by the one below, so peaks are rough and valleys calm. */
public final class AlpineNoise extends PatternNoise {
    private static final int LEVELS = 5;
    private static final double GAIN = 1.5D;

    private final long seed;
    private final FastNoiseDouble volume;

    public AlpineNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        volume = new FastNoiseDouble(this.seed);
        volume.setFrequency(1D);
    }

    @Override
    protected double sample(double x, double z) {
        double weight = 1D;
        double amplitude = 1D;
        double frequency = 0.62D;
        double sum = 0D;
        for (int level = 0; level < LEVELS; level++) {
            double ridge = ridge(LandShapes.simplex(seed + level, x * frequency, z * frequency)) * weight;
            sum += ridge * amplitude;
            weight = Math.min(1D, ridge * GAIN);
            amplitude *= 0.5D;
            frequency *= 2.13D;
        }
        return shape(sum);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double weight = 1D;
        double amplitude = 1D;
        double frequency = 0.62D;
        double sum = 0D;
        for (int level = 0; level < LEVELS - 1; level++) {
            double shift = level * 17.3D;
            double ridge = ridge(volume.GetSimplex(x * frequency + shift, y * frequency, z * frequency - shift)) * weight;
            sum += ridge * amplitude;
            weight = Math.min(1D, ridge * GAIN);
            amplitude *= 0.5D;
            frequency *= 2.13D;
        }
        return shape(sum);
    }

    private static double ridge(double value) {
        double ridge = 1D - Math.abs(value);
        return ridge * ridge;
    }

    private static double shape(double sum) {
        return LandShapes.clamp((sum - 0.1D) * 0.67D);
    }
}
