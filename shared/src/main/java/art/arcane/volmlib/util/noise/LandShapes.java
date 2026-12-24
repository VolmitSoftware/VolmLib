package art.arcane.volmlib.util.noise;

/** Hashing, easing and small simplex kernels for the land shapes, in exactly rounded arithmetic only. */
final class LandShapes {
    static final long PRIME_X = 0x9E3779B97F4A7C15L;
    static final long PRIME_Y = 0xC2B2AE3D27D4EB4FL;
    static final long PRIME_Z = 0x165667B19E3779F9L;
    static final double SKEW = 0.3660254037844386D;
    static final double UNSKEW = 0.21132486540518713D;
    static final double SIMPLEX_AMPLITUDE = 64.5D;
    private static final long MIX = 0xBF58476D1CE4E5B9L;
    private static final double UNIT_16 = 1D / 65535D;
    private static final double UNIT_8 = 1D / 255D;
    private static final double[] GRADIENTS = {
            1D, 0.41421356237309503D, 1D, -0.41421356237309503D, -1D, 0.41421356237309503D, -1D, -0.41421356237309503D,
            0.41421356237309503D, 1D, -0.41421356237309503D, 1D, 0.41421356237309503D, -1D, -0.41421356237309503D, -1D
    };

    private LandShapes() {
    }

    static long hash(long seed, long x, long y, long z) {
        return mix(seed ^ x * PRIME_X ^ y * PRIME_Y ^ z * PRIME_Z);
    }

    static long mix(long value) {
        value = (value ^ (value >>> 32)) * MIX;
        return value ^ (value >>> 29);
    }

    static double unit16(long hash, int shift) {
        return ((hash >>> shift) & 65535L) * UNIT_16;
    }

    static double unit8(long hash, int shift) {
        return ((hash >>> shift) & 255L) * UNIT_8;
    }

    /** A unit vector that depends on the seed alone. */
    static double headingX(long hash) {
        double slope = 2D * unit16(hash, 0) - 1D;
        return (1D - slope * slope) / (1D + slope * slope) * ((hash >>> 16 & 1L) == 0L ? 1D : -1D);
    }

    static double headingZ(long hash) {
        double slope = 2D * unit16(hash, 0) - 1D;
        return 2D * slope / (1D + slope * slope);
    }

    static double clamp(double value) {
        return Math.max(0D, Math.min(1D, value));
    }

    static double ease(double value) {
        double t = clamp(value);
        return t * t * (3D - 2D * t);
    }

    static double simplex(long seed, double x, double z) {
        double skew = (x + z) * SKEW;
        double floorX = Math.floor(x + skew);
        double floorZ = Math.floor(z + skew);
        double unskew = (floorX + floorZ) * UNSKEW;
        double x0 = x - (floorX - unskew);
        double z0 = z - (floorZ - unskew);
        boolean lower = x0 > z0;
        long baseX = (long) floorX * PRIME_X;
        long baseZ = (long) floorZ * PRIME_Z;
        double x1 = lower ? x0 - 1D + UNSKEW : x0 + UNSKEW;
        double z1 = lower ? z0 + UNSKEW : z0 - 1D + UNSKEW;
        double x2 = x0 - 1D + 2D * UNSKEW;
        double z2 = z0 - 1D + 2D * UNSKEW;
        long middle = lower ? (baseX + PRIME_X) ^ baseZ : baseX ^ (baseZ + PRIME_Z);
        return SIMPLEX_AMPLITUDE * (falloff(x0, z0) * gradient(seed ^ baseX ^ baseZ, x0, z0)
                + falloff(x1, z1) * gradient(seed ^ middle, x1, z1)
                + falloff(x2, z2) * gradient(seed ^ (baseX + PRIME_X) ^ (baseZ + PRIME_Z), x2, z2));
    }

    /** Two independent simplex fields on one lattice, packed as floats: read them with first and second. */
    static long simplexPair(long seedA, long seedB, double x, double z) {
        double skew = (x + z) * SKEW;
        double floorX = Math.floor(x + skew);
        double floorZ = Math.floor(z + skew);
        double unskew = (floorX + floorZ) * UNSKEW;
        double x0 = x - (floorX - unskew);
        double z0 = z - (floorZ - unskew);
        boolean lower = x0 > z0;
        long baseX = (long) floorX * PRIME_X;
        long baseZ = (long) floorZ * PRIME_Z;
        double x1 = lower ? x0 - 1D + UNSKEW : x0 + UNSKEW;
        double z1 = lower ? z0 + UNSKEW : z0 - 1D + UNSKEW;
        double x2 = x0 - 1D + 2D * UNSKEW;
        double z2 = z0 - 1D + 2D * UNSKEW;
        long corner0 = baseX ^ baseZ;
        long corner1 = lower ? (baseX + PRIME_X) ^ baseZ : baseX ^ (baseZ + PRIME_Z);
        long corner2 = (baseX + PRIME_X) ^ (baseZ + PRIME_Z);
        double t0 = falloff(x0, z0);
        double t1 = falloff(x1, z1);
        double t2 = falloff(x2, z2);
        double a = t0 * gradient(seedA ^ corner0, x0, z0) + t1 * gradient(seedA ^ corner1, x1, z1)
                + t2 * gradient(seedA ^ corner2, x2, z2);
        double b = t0 * gradient(seedB ^ corner0, x0, z0) + t1 * gradient(seedB ^ corner1, x1, z1)
                + t2 * gradient(seedB ^ corner2, x2, z2);
        return (Float.floatToRawIntBits((float) (a * SIMPLEX_AMPLITUDE)) & 0xFFFFFFFFL)
                | ((long) Float.floatToRawIntBits((float) (b * SIMPLEX_AMPLITUDE)) << 32);
    }

    static double first(long pair) {
        return Float.intBitsToFloat((int) pair);
    }

    static double second(long pair) {
        return Float.intBitsToFloat((int) (pair >>> 32));
    }

    static int gradientIndex(long hash) {
        return (int) (((hash ^ (hash >>> 32)) * MIX) >>> 61) << 1;
    }

    static double gradientX(int index) {
        return GRADIENTS[index];
    }

    static double gradientZ(int index) {
        return GRADIENTS[index + 1];
    }

    private static double gradient(long hash, double x, double z) {
        int index = gradientIndex(hash);
        return x * GRADIENTS[index] + z * GRADIENTS[index + 1];
    }

    private static double falloff(double x, double z) {
        double t = Math.max(0D, 0.5D - x * x - z * z);
        t *= t;
        return t * t;
    }
}
