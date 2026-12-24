package art.arcane.volmlib.util.noise;

/** A soft mask: zero or one almost everywhere, with a short way between them. Meant for mixing two fields. */
public final class PatchesNoise extends PatternNoise {
    private static final double SOFTNESS = 0.3D;

    private final long broad;
    private final long ragged;
    private final FastNoiseDouble volume;

    public PatchesNoise(long seed) {
        broad = LandShapes.mix(seed + 1L);
        ragged = LandShapes.mix(seed + 2L);
        volume = new FastNoiseDouble(broad);
        volume.setFrequency(1D);
    }

    @Override
    protected double sample(double x, double z) {
        return mask(LandShapes.simplex(broad, x * 0.6D, z * 0.6D) + 0.3D * LandShapes.simplex(ragged, x * 2.1D, z * 2.1D));
    }

    @Override
    protected double sample(double x, double y, double z) {
        return mask(volume.GetSimplex(x * 0.6D, y * 0.6D, z * 0.6D) + 0.3D * volume.GetSimplex(x * 2.1D + 19.7D, y * 2.1D, z * 2.1D));
    }

    private static double mask(double field) {
        return LandShapes.ease(field / SOFTNESS + 0.5D);
    }
}
