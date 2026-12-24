package art.arcane.volmlib.util.noise;

/** Winding threads that thicken, thin out and end. In volumes they are round tubes. */
public final class VeinsNoise extends PatternNoise {
    private final long path;
    private final long width;
    private final FastNoiseDouble volume;

    public VeinsNoise(long seed) {
        path = LandShapes.mix(seed + 1L);
        width = LandShapes.mix(seed + 2L);
        volume = new FastNoiseDouble(path);
        volume.setFrequency(1D);
    }

    @Override
    protected double sample(double x, double z) {
        long pair = LandShapes.simplexPair(path, width, x * 1.3D, z * 1.3D);
        double reach = 0.13D + 0.3D * LandShapes.second(pair);
        double distance = Math.abs(LandShapes.first(pair));
        return distance >= reach ? 0D : (1D - LandShapes.ease(distance / reach)) * Math.min(1D, reach * 7D);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double first = volume.GetSimplex(x * 1.3D, y * 1.3D, z * 1.3D);
        double second = volume.GetSimplex(x * 1.3D + 57.3D, y * 1.3D - 31.7D, z * 1.3D + 11.9D);
        return 1D - LandShapes.ease((first * first + second * second) / 0.09D);
    }
}
