package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;

/** Hexagons that hold smaller hexagons, down to the size a subclass stops at. */
abstract class NestedHexagonNoise extends HexagonalNoise {
    private static final int MAX_DEPTH = 5;

    private final long seed;
    private final double own;

    NestedHexagonNoise(RNG random, double own) {
        super(random);
        seed = random.lmax();
        this.own = own;
    }

    /** What {@link #divides} gets for every hexagon inside the big one around this center. */
    protected abstract double detail(double centerX, double centerZ);

    protected abstract boolean divides(int level, double detail, double random);

    @Override
    protected final double sample(double x, double y, double z) {
        double localR = z * (2D / 3D);
        double localQ = x / SQRT_3 - localR * 0.5D;
        double localS = -localQ - localR;
        double q = Math.rint(localQ);
        double r = Math.rint(localR);
        double s = Math.rint(localS);
        double missQ = Math.abs(q - localQ);
        double missR = Math.abs(r - localR);
        double missS = Math.abs(s - localS);
        if (missQ > missR && missQ > missS) {
            q = -r - s;
        } else if (missR > missS) {
            r = -q - s;
        }
        localQ -= q;
        localR -= r;
        long hash = LandShapes.hash(seed, (long) q, 0L, (long) r);
        double detail = detail(centerX(q, r), centerZ(r));
        double radius = 1D;
        for (int level = 0; level < MAX_DEPTH && divides(level, detail, LandShapes.unit16(hash, 0)); level++) {
            int child = child(localQ, localR);
            if (child == NO_CHILD) {
                break;
            }
            double childQ = childQ(child);
            double childR = childR(child);
            q += childQ * radius;
            r += childR * radius;
            radius *= THIRD;
            localQ = (localQ - childQ) * 3D;
            localR = (localR - childR) * 3D;
            hash = LandShapes.mix(hash + (child + 1L) * LandShapes.PRIME_X);
        }
        return heat(centerX(q, r), y, centerZ(r)) * (1D - own) + LandShapes.unit16(hash, 40) * own;
    }
}
