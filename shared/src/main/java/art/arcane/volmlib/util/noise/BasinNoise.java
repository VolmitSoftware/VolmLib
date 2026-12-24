package art.arcane.volmlib.util.noise;

/** Wide bowls: level floors at different heights, held apart by broad soft rims. */
public final class BasinNoise extends PatternNoise {
    private static final double CELLS = 0.7D;
    private static final double SIDE = 0.42D;

    private final long seed;
    private final long warpX;
    private final long warpZ;

    public BasinNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 0.95D, z * 0.95D);
        double px = (x * 0.8D - z * 0.6D) * CELLS + LandShapes.first(warp) * 0.17D;
        double pz = (x * 0.6D + z * 0.8D) * CELLS + LandShapes.second(warp) * 0.17D;
        long cellX = (long) Math.floor(px);
        long cellZ = (long) Math.floor(pz);
        double nearest = Double.MAX_VALUE;
        double second = Double.MAX_VALUE;
        long owner = 0L;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = px - (pointX + 0.12D + 0.76D * LandShapes.unit8(hash, 0));
                double deltaZ = pz - (pointZ + 0.12D + 0.76D * LandShapes.unit8(hash, 8));
                double distance = deltaX * deltaX + deltaZ * deltaZ;
                if (distance < nearest) {
                    second = nearest;
                    nearest = distance;
                    owner = hash;
                } else if (distance < second) {
                    second = distance;
                }
            }
        }
        double rim = LandShapes.clamp(0.78D + 0.4D * LandShapes.first(warp));
        double floor = 0.38D * LandShapes.unit8(owner, 24);
        double side = LandShapes.ease((second - nearest) / SIDE);
        return side == 1D ? floor : rim + (floor - rim) * side;
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
