package art.arcane.volmlib.util.noise;

/** Low stretched hills lined up with the flow that shaped them: blunt at one end, tapered at the other. */
public final class DrumlinsNoise extends PatternNoise {
    private static final double PRESENCE = 0.85D;

    private final long seed;
    private final long bendX;
    private final long bendZ;
    private final double headingX;
    private final double headingZ;

    public DrumlinsNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        bendX = LandShapes.mix(seed + 1L);
        bendZ = LandShapes.mix(seed + 2L);
        headingX = LandShapes.headingX(this.seed);
        headingZ = LandShapes.headingZ(this.seed);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(bendX, bendZ, x * 0.5D, z * 0.5D);
        double along = (x * headingX + z * headingZ) * 0.72D + LandShapes.first(warp) * 0.3D;
        double across = (z * headingX - x * headingZ) * 2.1D + LandShapes.second(warp) * 0.55D;
        long cellX = (long) Math.floor(along);
        long cellZ = (long) Math.floor(across);
        double top = 0D;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = along - (pointX + LandShapes.unit8(hash, 0));
                double deltaZ = across - (pointZ + 0.1D + 0.8D * LandShapes.unit8(hash, 8));
                double radius = 0.36D + 0.24D * LandShapes.unit8(hash, 16);
                double taper = deltaX > 0D ? 0.62D : 1.5D;
                double inside = 1D - (deltaX * deltaX * taper + deltaZ * deltaZ) / (radius * radius);
                if (inside <= 0D || LandShapes.unit8(hash, 32) > PRESENCE) {
                    continue;
                }
                top = Math.max(top, inside * inside * (3D - 2D * inside) * (0.4D + 0.6D * LandShapes.unit8(hash, 24)));
            }
        }
        return top;
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
