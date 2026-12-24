package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;

/** Pointed-top hexagons of radius 1. A child is a hexagon of a third of the size, in the middle or at one of the corners. */
abstract class HexagonalNoise implements NoiseGenerator, OctaveNoise {
    static final double SQRT_3 = Math.sqrt(3D);
    static final double THIRD = 1D / 3D;
    static final int NO_CHILD = -1;
    private static final double[] CHILD_Q = {0D, 4D / 9D, 2D / 9D, -2D / 9D, -4D / 9D, -2D / 9D, 2D / 9D};
    private static final double[] CHILD_R = {0D, -2D / 9D, 2D / 9D, 4D / 9D, 2D / 9D, -2D / 9D, -4D / 9D};
    private static final double HEAT_SCALE = 15D;

    private final SimplexNoise heat;

    HexagonalNoise(RNG random) {
        heat = new SimplexNoise(random.lmax());
    }

    @Override
    public final void setOctaves(int octaves) {
        heat.setOctaves(octaves);
    }

    @Override
    public final double noise(double x) {
        return sample(x, 0D, 0D);
    }

    @Override
    public final double noise(double x, double z) {
        return sample(x, 0D, z);
    }

    @Override
    public final double noise(double x, double y, double z) {
        return sample(x, y, z);
    }

    protected abstract double sample(double x, double y, double z);

    /** The color of a hexagon with this center. It slides through a flat field with the height. */
    final double heat(double centerX, double y, double centerZ) {
        return heat.noise((centerX + y * 0.6D) * HEAT_SCALE, (centerZ - y * 0.8D) * HEAT_SCALE);
    }

    static double centerX(double q, double r) {
        return SQRT_3 * (q + r * 0.5D);
    }

    static double centerZ(double r) {
        return 1.5D * r;
    }

    static double childQ(int child) {
        return CHILD_Q[child];
    }

    static double childR(int child) {
        return CHILD_R[child];
    }

    static int child(double q, double r) {
        if (inChild(q, r)) {
            return 0;
        }
        double s = -q - r;
        double alongQ = Math.abs(q);
        double alongR = Math.abs(r);
        double alongS = Math.abs(s);
        int child;
        if (alongQ >= alongR && alongQ >= alongS) {
            child = q > 0D ? 1 : 4;
        } else if (alongR >= alongS) {
            child = r > 0D ? 3 : 6;
        } else {
            child = s > 0D ? 5 : 2;
        }
        return inChild(q - CHILD_Q[child], r - CHILD_R[child]) ? child : NO_CHILD;
    }

    private static boolean inChild(double q, double r) {
        return Math.abs(2D * q + r) <= THIRD && Math.abs(q + 2D * r) <= THIRD && Math.abs(q - r) <= THIRD;
    }
}
