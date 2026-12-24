package art.arcane.volmlib.util.noise;

/** Broken ring islands around calm shallow lagoons, on a level sea floor. */
public final class AtollsNoise extends PatternNoise {
    private static final double CELLS = 0.85D;
    private static final double LAGOON = 0.3D;

    private final long seed;
    private final long warpX;
    private final long warpZ;

    public AtollsNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        warpX = LandShapes.mix(seed + 1L);
        warpZ = LandShapes.mix(seed + 2L);
    }

    @Override
    protected double sample(double x, double z) {
        long warp = LandShapes.simplexPair(warpX, warpZ, x * 1.9D, z * 1.9D);
        double px = (x * 0.8D - z * 0.6D) * CELLS + LandShapes.first(warp) * 0.08D;
        double pz = (x * 0.6D + z * 0.8D) * CELLS + LandShapes.second(warp) * 0.08D;
        double unbroken = LandShapes.ease((LandShapes.first(warp) + 0.5D) / 0.35D);
        long cellX = (long) Math.floor(px);
        long cellZ = (long) Math.floor(pz);
        double top = 0D;
        for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
            long pointZ = cellZ + offsetZ;
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                long pointX = cellX + offsetX;
                long hash = LandShapes.hash(seed, pointX, 0L, pointZ);
                double deltaX = px - (pointX + 0.2D + 0.6D * LandShapes.unit8(hash, 0));
                double deltaZ = pz - (pointZ + 0.2D + 0.6D * LandShapes.unit8(hash, 8));
                double radius = 0.2D + 0.24D * LandShapes.unit8(hash, 16);
                double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ) - radius;
                if (distance >= 0.13D) {
                    continue;
                }
                double ring = Math.max(0D, 1D - Math.abs(distance) / 0.13D);
                double lagoon = LAGOON * LandShapes.ease(-distance / 0.1D);
                top = Math.max(top, Math.max(lagoon, ring * ring * (3D - 2D * ring) * unbroken * (0.65D + 0.35D * LandShapes.unit8(hash, 24))));
            }
        }
        return top;
    }

    @Override
    protected double sample(double x, double y, double z) {
        return sample(x + y * 0.6D, z - y * 0.8D);
    }
}
