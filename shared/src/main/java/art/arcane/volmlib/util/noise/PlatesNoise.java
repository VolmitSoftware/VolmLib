package art.arcane.volmlib.util.noise;

/** Broken plates tilted against each other, with pressure ridges along the seams. */
public final class PlatesNoise extends PatternNoise {
    private static final double CELLS = 0.85D;
    private static final double RIDGE = 0.11D;
    private static final double SEAM_WARP = 0.035D;

    private final long seed;
    private final long warpX;
    private final long warpZ;

    public PlatesNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 5.3D, z * 5.3D);
        return plates(x * CELLS, 0D, z * CELLS, LandShapes.first(warp) * SEAM_WARP, LandShapes.second(warp) * SEAM_WARP, 0);
    }

    @Override
    protected double sample(double x, double y, double z) {
        return plates(x * CELLS, y * CELLS, z * CELLS, 0D, 0D, 1);
    }

    private double plates(double plainX, double y, double plainZ, double warpX, double warpZ, int layers) {
        double x = plainX + warpX;
        double z = plainZ + warpZ;
        long cellX = (long) Math.floor(x);
        long cellY = (long) Math.floor(y);
        long cellZ = (long) Math.floor(z);
        double nearest = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        long owner = 0L;
        long rival = 0L;
        double ownerX = 0D;
        double ownerY = 0D;
        double ownerZ = 0D;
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
                        rival = owner;
                        nearest = distance;
                        owner = hash;
                        ownerX = deltaX;
                        ownerY = deltaY;
                        ownerZ = deltaZ;
                    } else if (distance < second) {
                        second = distance;
                        rival = hash;
                    }
                }
            }
        }
        double tilt = (ownerX - warpX) * (LandShapes.unit8(owner, 24) - 0.5D) + (ownerZ - warpZ) * (LandShapes.unit8(owner, 32) - 0.5D)
                + ownerY * (LandShapes.unit8(owner, 40) - 0.5D);
        double plate = 0.34D + 0.8D * tilt + 0.16D * (LandShapes.unit8(owner, 48) - 0.5D);
        double closeness = Math.max(0D, 1D - (second - nearest) / (RIDGE * 2D));
        double pressure = LandShapes.unit8(LandShapes.mix(owner ^ rival), 0);
        double ridge = closeness * closeness * (0.12D + 0.55D * pressure * pressure);
        return LandShapes.clamp(plate + ridge);
    }
}
