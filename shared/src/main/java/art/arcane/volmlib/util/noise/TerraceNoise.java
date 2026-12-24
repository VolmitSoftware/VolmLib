package art.arcane.volmlib.util.noise;

/** Mesa steps: a rough hill cut into level treads with steep risers. */
public final class TerraceNoise extends PatternNoise {
    private static final double STEPS = 8D;
    private static final double RISER = 0.2D;

    private final long broad;
    private final long middle;
    private final long fine;
    private final FastNoiseDouble volume;

    public TerraceNoise(long seed) {
        broad = LandShapes.mix(seed + 1L);
        middle = LandShapes.mix(seed + 2L);
        fine = LandShapes.mix(seed + 3L);
        volume = new FastNoiseDouble(broad);
        volume.setFrequency(1D);
    }

    @Override
    protected double sample(double x, double z) {
        return steps(LandShapes.simplex(broad, x * 0.75D, z * 0.75D)
                + 0.32D * LandShapes.simplex(middle, x * 2.1D, z * 2.1D)
                + 0.1D * LandShapes.simplex(fine, x * 6.3D, z * 6.3D));
    }

    @Override
    protected double sample(double x, double y, double z) {
        return steps(volume.GetSimplex(x * 0.75D, y * 0.75D, z * 0.75D)
                + 0.32D * volume.GetSimplex(x * 2.1D + 19.7D, y * 2.1D, z * 2.1D)
                + 0.1D * volume.GetSimplex(x * 6.3D, y * 6.3D + 31.1D, z * 6.3D));
    }

    private static double steps(double field) {
        double height = LandShapes.clamp(0.5D + field * 0.52D) * STEPS;
        double tread = Math.min(STEPS - 1D, Math.floor(height));
        double riser = LandShapes.ease((height - tread - 1D + RISER) / RISER);
        return tread == STEPS - 1D ? 1D : (tread + riser) / (STEPS - 1D);
    }
}
