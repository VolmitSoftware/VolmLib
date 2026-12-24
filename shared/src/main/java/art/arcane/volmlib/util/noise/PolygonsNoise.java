package art.arcane.volmlib.util.noise;

/** Level cells walled in by low rims of even width, like dried mud or salt pans. */
public final class PolygonsNoise extends PatternNoise {
    private static final double CELLS = 1.6D;
    private static final double RIM = 0.06D;
    /** Two cell points are never further apart than 2.4, so beyond this gap no side is within a rim. */
    private static final double REACH = 2D * 1.4D * RIM * 2.4D;

    private final long seed;

    public PolygonsNoise(long seed) {
        this.seed = LandShapes.mix(seed);
    }

    @Override
    protected double sample(double x, double z) {
        double px = (x * 0.8D - z * 0.6D) * CELLS;
        double pz = (x * 0.6D + z * 0.8D) * CELLS;
        long cellX = (long) Math.floor(px);
        long cellZ = (long) Math.floor(pz);
        double nearest = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        double nearX = 0D;
        double nearZ = 0D;
        long owner = 0L;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = px - centre(pointX, hash, 0);
                double deltaZ = pz - centre(pointZ, hash, 8);
                double distance = deltaX * deltaX + deltaZ * deltaZ;
                if (distance < nearest) {
                    second = nearest;
                    nearest = distance;
                    nearX = deltaX;
                    nearZ = deltaZ;
                    owner = hash;
                } else if (distance < second) {
                    second = distance;
                }
            }
        }
        double floor = 0.45D * LandShapes.unit8(owner, 24);
        if (second - nearest >= REACH) {
            return floor;
        }
        double border = border(px, pz, cellX, cellZ, nearest, nearX, nearZ);
        double rise = LandShapes.ease((border - RIM * 0.4D) / RIM);
        return rise == 1D ? floor : 1D + (floor - 1D) * rise;
    }

    /** Distance to the closest side of the cell that owns the point. */
    private double border(double px, double pz, long cellX, long cellZ, double nearest, double nearX, double nearZ) {
        double border = 1D;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = px - centre(pointX, hash, 0);
                double deltaZ = pz - centre(pointZ, hash, 8);
                double apartX = nearX - deltaX;
                double apartZ = nearZ - deltaZ;
                double apart = apartX * apartX + apartZ * apartZ;
                if (apart > 0D) {
                    border = Math.min(border, (deltaX * deltaX + deltaZ * deltaZ - nearest) / (2D * Math.sqrt(apart)));
                }
            }
        }
        return border;
    }

    private static double centre(long point, long hash, int shift) {
        return point + 0.15D + 0.7D * LandShapes.unit8(hash, shift);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
