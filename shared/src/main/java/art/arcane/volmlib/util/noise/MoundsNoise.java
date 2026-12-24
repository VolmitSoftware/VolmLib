package art.arcane.volmlib.util.noise;

/** Soft rounded domes of mixed size, with level ground between them. */
public final class MoundsNoise extends PatternNoise {
    private static final double BEND = 0.085D;

    private final long large;
    private final long small;
    private final long bendX;
    private final long bendZ;

    public MoundsNoise(long seed) {
        large = LandShapes.mix(seed + 1L);
        small = LandShapes.mix(seed + 2L);
        bendX = LandShapes.mix(seed + 3L);
        bendZ = LandShapes.mix(seed + 4L);
    }

    @Override
    protected double sample(double x, double z) {
        long bend = LandShapes.simplexPair(bendX, bendZ, x * 2.2D, z * 2.2D);
        double wx = x + LandShapes.first(bend) * BEND;
        double wz = z + LandShapes.second(bend) * BEND;
        double big = domes(large, wx * 0.95D, 0D, wz * 0.95D, 0);
        double little = domes(small, wx * 2.3D, 0D, wz * 2.3D, 0) * 0.42D;
        return big + little * Math.max(0D, 1D - 3D * big);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double big = domes(large, x * 0.95D, y * 0.95D, z * 0.95D, 1);
        double little = domes(small, x * 2.3D, y * 2.3D, z * 2.3D, 1) * 0.42D;
        return big + little * Math.max(0D, 1D - 3D * big);
    }

    private static double domes(long seed, double x, double y, double z, int layers) {
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double gap = 1D;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double deltaX = x - pointX - LandShapes.unit8(hash, 0);
                    double deltaZ = z - pointZ - LandShapes.unit8(hash, 8);
                    double deltaY = layers == 0 ? 0D : y - pointY - LandShapes.unit8(hash, 16);
                    double distance = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
                    double size = LandShapes.unit8(hash, 24);
                    double radius = 0.2D + 0.34D * size;
                    double inside = 1D - distance / (radius * radius);
                    if (inside <= 0D) {
                        continue;
                    }
                    double body = Math.min(1D, inside * (1D + 0.45D * size));
                    double dome = body * body * (3D - 2D * body);
                    gap *= 1D - dome * (0.35D + 0.6D * size);
                }
            }
        }
        return 1D - gap;
    }
}
