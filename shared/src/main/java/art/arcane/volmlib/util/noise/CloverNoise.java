package art.arcane.volmlib.util.noise;

public final class CloverNoise extends PatternNoise {
    private static final double MARGIN = 0.1D;
    private static final double SPREAD = 0.8D;
    private static final double REACH = 1.21D;
    private static final double NOTHING_NEAR = 1E-9D;

    private final long seed;

    public CloverNoise(long seed) {
        this.seed = LandShapes.mix(seed);
    }

    // A point stays MARGIN away from the edge of its cell, so none outside the 3 by 3 block comes within reach.
    @Override
    protected double sample(double x, double z) {
        double turnedX = x * 0.8D - z * 0.6D;
        double turnedZ = x * 0.6D + z * 0.8D;
        long cellX = (long) Math.floor(turnedX);
        long cellZ = (long) Math.floor(turnedZ);
        double sum = 0.5D * NOTHING_NEAR;
        double weights = NOTHING_NEAR;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = turnedX - pointX - MARGIN - SPREAD * LandShapes.unit16(hash, 0);
                double deltaZ = turnedZ - pointZ - MARGIN - SPREAD * LandShapes.unit16(hash, 16);
                double weight = weight(REACH - deltaX * deltaX - deltaZ * deltaZ, hash);
                sum += weight * LandShapes.unit16(hash, 32);
                weights += weight;
            }
        }
        return sum / weights;
    }

    @Override
    protected double sample(double x, double y, double z) {
        double turnedX = x * 0.8D - z * 0.6D;
        double turnedZ = x * 0.6D + z * 0.8D;
        long cellX = (long) Math.floor(turnedX);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(turnedZ);
        double sum = 0.5D * NOTHING_NEAR;
        double weights = NOTHING_NEAR;
        for (int offsetY = -1; offsetY <= 1; offsetY++) {
            long pointY = cellY + offsetY;
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                long pointZ = cellZ + offsetZ;
                for (int offsetX = -1; offsetX <= 1; offsetX++) {
                    long pointX = cellX + offsetX;
                    long hash = LandShapes.hash(seed, pointX, pointY, pointZ);
                    double deltaX = turnedX - pointX - MARGIN - SPREAD * LandShapes.unit16(hash, 0);
                    double deltaY = y - pointY - MARGIN - SPREAD * LandShapes.unit8(hash, 56);
                    double deltaZ = turnedZ - pointZ - MARGIN - SPREAD * LandShapes.unit16(hash, 16);
                    double weight = weight(REACH - deltaX * deltaX - deltaY * deltaY - deltaZ * deltaZ, hash);
                    sum += weight * LandShapes.unit16(hash, 32);
                    weights += weight;
                }
            }
        }
        return sum / weights;
    }

    private static double weight(double closeness, long hash) {
        double weight = Math.max(0D, closeness);
        weight *= weight * weight;
        return weight * weight * (0.15D + LandShapes.unit8(hash, 48));
    }
}
