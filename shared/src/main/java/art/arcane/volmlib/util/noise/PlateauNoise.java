package art.arcane.volmlib.util.noise;

/** Level shelves: one constant height per warped cell, eased into the next one across a ramp of changing width. */
public final class PlateauNoise extends PatternNoise {
    static final double CELLS = 0.72D;
    static final double WARP = 0.2D;
    static final double WARP_FREQUENCY = 1.3D;
    private static final double RAMP = 0.24D;
    private static final double RAMP_SPREAD = 0.2D;
    private static final double HEIGHTS = 6D;

    final long seed;
    final long warpX;
    final long warpZ;

    public PlateauNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * WARP_FREQUENCY, z * WARP_FREQUENCY);
        double bendX = LandShapes.first(warp);
        return shelves((x * 0.8D - z * 0.6D) * CELLS + bendX * WARP, 0D,
                (x * 0.6D + z * 0.8D) * CELLS + LandShapes.second(warp) * WARP, steepness(bendX), 0);
    }

    @Override
    protected double sample(double x, double y, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, (x + y * 0.6D) * WARP_FREQUENCY, (z - y * 0.8D) * WARP_FREQUENCY);
        double bendX = LandShapes.first(warp);
        return shelves(x * CELLS + bendX * WARP, y * CELLS, z * CELLS + LandShapes.second(warp) * WARP, steepness(bendX), 1);
    }

    double shelves(double x, double y, double z, double steepness, int layers) {
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double nearest = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        long owner = 0L;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double distance = distance(hash, x, y, z, pointX, pointY, pointZ, layers);
                    if (distance < nearest) {
                        second = nearest;
                        nearest = distance;
                        owner = hash;
                    } else if (distance < second) {
                        second = distance;
                    }
                }
            }
        }
        if ((second - nearest) * steepness >= 1D) {
            return height(owner);
        }
        return ramp(x, y, z, cellX, cellY, cellZ, steepness, layers, nearest);
    }

    private double ramp(double x, double y, double z, long cellX, long cellY, long cellZ, double steepness, int layers, double nearest) {
        double sum = 0D;
        double weights = 0D;
        for (int offsetY = -layers; offsetY <= layers; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double distance = distance(hash, x, y, z, pointX, pointY, pointZ, layers);
                    double weight = Math.max(0D, 1D - (distance - nearest) * steepness);
                    weight *= weight;
                    sum += weight * height(hash);
                    weights += weight;
                }
            }
        }
        return sum / weights;
    }

    private static double distance(long hash, double x, double y, double z, long pointX, long pointY, long pointZ, int layers) {
        double deltaX = x - centreX(hash, pointX);
        double deltaZ = z - centreZ(hash, pointZ);
        double deltaY = layers == 0 ? 0D : y - centreY(hash, pointY);
        return deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
    }

    static double centreX(long hash, long pointX) {
        return pointX + (0.1D + 0.8D * LandShapes.unit16(hash, 0));
    }

    static double centreY(long hash, long pointY) {
        return pointY + (0.1D + 0.8D * LandShapes.unit8(hash, 32));
    }

    static double centreZ(long hash, long pointZ) {
        return pointZ + (0.1D + 0.8D * LandShapes.unit16(hash, 16));
    }

    static double steepness(double bend) {
        return 1D / (RAMP + RAMP_SPREAD * bend);
    }

    static double height(long hash) {
        return Math.min(HEIGHTS - 1D, Math.floor(LandShapes.unit16(hash, 48) * HEIGHTS)) / (HEIGHTS - 1D);
    }
}
