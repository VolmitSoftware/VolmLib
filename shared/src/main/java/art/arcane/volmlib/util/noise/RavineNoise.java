package art.arcane.volmlib.util.noise;

/** Level top cut by winding main channels, with side channels that grow shallower away from them. */
public final class RavineNoise extends PatternNoise {
    /** Side channels keep a level floor of about two blocks, so a shallow one never narrows to a scratch. */
    private static final double SIDE_FLOOR = 0.055D;

    private final long seed;
    private final long side;
    private final long warpX;
    private final long warpZ;

    public RavineNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        side = LandShapes.mix(seed + 3L);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 1.6D, z * 1.6D);
        double wx = x + LandShapes.first(warp) * 0.22D;
        double wz = z + LandShapes.second(warp) * 0.22D;
        double main = border(seed, wx * 0.7D, 0D, wz * 0.7D, 0);
        double reach = 1D - main / 0.45D;
        double depth = 1D - LandShapes.ease(main / 0.13D);
        if (reach <= 0D) {
            return 1D;
        }
        double branch = border(side, wx * 1.9D, 0D, wz * 1.9D, 0);
        double cut = reach * (1D - LandShapes.ease((branch - SIDE_FLOOR) / 0.12D));
        return 1D - Math.max(depth, cut * 0.8D);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double main = border(seed, x * 0.7D, y * 0.7D, z * 0.7D, 1);
        return LandShapes.ease(main / 0.13D);
    }

    private static double border(long seed, double x, double y, double z, int layers) {
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double nearest = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double deltaX = x - pointX - 0.1D - 0.8D * LandShapes.unit8(hash, 0);
                    double deltaZ = z - pointZ - 0.1D - 0.8D * LandShapes.unit8(hash, 8);
                    double deltaY = layers == 0 ? 0D : y - pointY - 0.1D - 0.8D * LandShapes.unit8(hash, 16);
                    double distance = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
                    if (distance < nearest) {
                        second = nearest;
                        nearest = distance;
                    } else if (distance < second) {
                        second = distance;
                    }
                }
            }
        }
        return second - nearest;
    }
}
