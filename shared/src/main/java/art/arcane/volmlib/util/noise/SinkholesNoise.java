package art.arcane.volmlib.util.noise;

/** Level ground broken by round pits with steep walls and level bottoms. */
public final class SinkholesNoise extends PatternNoise {
    private static final double CELLS = 1.15D;
    private static final double PRESENCE = 0.72D;

    private final long seed;
    private final long warpX;
    private final long warpZ;

    public SinkholesNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 2.4D, z * 2.4D);
        return ground((x * 0.8D - z * 0.6D) * CELLS + LandShapes.first(warp) * 0.07D, 0D,
                (x * 0.6D + z * 0.8D) * CELLS + LandShapes.second(warp) * 0.07D, 0);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return ground(x * CELLS, y * CELLS, z * CELLS, 1);
    }

    private double ground(double x, double y, double z, int layers) {
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double pit = 0D;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double deltaX = x - (pointX + 0.1D + 0.8D * LandShapes.unit8(hash, 0));
                    double deltaZ = z - (pointZ + 0.1D + 0.8D * LandShapes.unit8(hash, 8));
                    double deltaY = layers == 0 ? 0D : y - (pointY + 0.1D + 0.8D * LandShapes.unit8(hash, 16));
                    double distance = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
                    double size = LandShapes.unit8(hash, 24);
                    double radius = 0.13D + 0.34D * size * size;
                    if (distance >= radius * radius || LandShapes.unit8(hash, 32) > PRESENCE) {
                        continue;
                    }
                    double inside = 1D - Math.sqrt(distance) / radius;
                    double depth = 0.3D + 0.35D * size + 0.35D * LandShapes.unit8(hash, 40);
                    pit = Math.max(pit, depth * LandShapes.ease(inside * (1.7D + 1.6D * size)));
                }
            }
        }
        return 1D - pit;
    }
}
