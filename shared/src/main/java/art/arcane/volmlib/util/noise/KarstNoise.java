package art.arcane.volmlib.util.noise;

/** Groups of steep towers and cones with open level ground between them. */
public final class KarstNoise extends PatternNoise {
    private static final double CELLS = 1.5D;
    private static final double GROUPS = 0.21D;
    private static final double PRESENCE = 0.58D;
    private static final double PRESENCE_RANGE = 0.75D;
    private static final double WARP = 0.1D;

    private final long seed;
    private final long warpX;
    private final long warpZ;
    private final long groups;

    public KarstNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
        groups = LandShapes.mix(seed + 3L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 2.9D, z * 2.9D);
        return towers((x * 0.8D - z * 0.6D) * CELLS + LandShapes.first(warp) * WARP, 0D,
                (x * 0.6D + z * 0.8D) * CELLS + LandShapes.second(warp) * WARP, 0);
    }

    @Override
    protected double sample(double x, double y, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, (x + y * 0.6D) * 2.9D, (z - y * 0.8D) * 2.9D);
        return towers(x * CELLS + LandShapes.first(warp) * WARP, y * CELLS, z * CELLS + LandShapes.second(warp) * WARP, 1);
    }

    private double towers(double x, double y, double z, int layers) {
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double top = 0D;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double deltaX = x - pointX - 0.15D - 0.7D * LandShapes.unit8(hash, 0);
                    double deltaZ = z - pointZ - 0.15D - 0.7D * LandShapes.unit8(hash, 8);
                    double deltaY = layers == 0 ? 0D : y - pointY - 0.15D - 0.7D * LandShapes.unit8(hash, 16);
                    double distance = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
                    double radius = 0.24D + 0.24D * LandShapes.unit8(hash, 24);
                    if (distance >= radius * radius) {
                        continue;
                    }
                    double group = LandShapes.simplex(groups, pointX * GROUPS, (pointZ + 7D * pointY) * GROUPS);
                    double spare = PRESENCE + PRESENCE_RANGE * group - LandShapes.unit8(hash, 32);
                    if (spare <= 0D) {
                        continue;
                    }
                    double inside = 1D - Math.sqrt(distance) / radius;
                    double bluntness = 1.15D + 1.7D * LandShapes.unit8(hash, 40);
                    double height = (0.45D + 0.55D * LandShapes.unit8(hash, 48)) * (0.55D + 0.45D * Math.min(1D, spare * 2.5D));
                    top = Math.max(top, height * LandShapes.ease(inside * bluntness));
                }
            }
        }
        return top;
    }
}
