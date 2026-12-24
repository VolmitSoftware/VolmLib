package art.arcane.volmlib.util.noise;

import org.junit.Test;

import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/** Holds the simplex kernels to the branching code they replaced, bit for bit. */
public final class FastNoiseDoubleSimplexParityTest {
    private static final double[] GRAD_2D = {-1D, -1D, 1D, -1D, -1D, 1D, 1D, 1D, 0D, -1D, -1D, 0D, 0D, 1D, 1D, 0D};
    private static final double[] GRAD_3D = {
            1D, 1D, 0D, -1D, 1D, 0D, 1D, -1D, 0D, -1D, -1D, 0D,
            1D, 0D, 1D, -1D, 0D, 1D, 1D, 0D, -1D, -1D, 0D, -1D,
            0D, 1D, 1D, 0D, -1D, 1D, 0D, 1D, -1D, 0D, -1D, -1D,
            1D, 1D, 0D, 0D, -1D, 1D, -1D, 1D, 0D, 0D, -1D, -1D
    };
    private static final long X_PRIME = 1619L;
    private static final long Y_PRIME = 31337L;
    private static final long Z_PRIME = 6971L;
    private static final double F3 = 1.0 / 3.0;
    private static final double G3 = 1.0 / 6.0;
    private static final double G33 = G3 * 3 - 1;
    private static final double F2 = 0.5 * (Math.sqrt(3.0) - 1.0);
    private static final double G2 = (3.0 - Math.sqrt(3.0)) / 6.0;
    private static final double[] REACHES = {1D, 40D, 5_000D, 30_000_000D, 3.0e9D, 1.0e15D};
    private static final double[] SPECIAL = {0D, -0D, 0.5D, 1D, -1D, 2D, 1D / 3D, -1D / 3D, 0x1.0p-1074D, 0x1.0p-30D,
            4096D, -4096D, 30_000_000D, -30_000_000D, 0x1.0p53D, -0x1.0p53D};

    @Test
    public void planarSimplexMatchesTheBranchingReference() {
        SplittableRandom random = new SplittableRandom(20261224L);
        for (long seed : new long[]{0L, 1337L, -1L, Long.MIN_VALUE, Long.MAX_VALUE, 0x6A09E667F3BCC909L}) {
            FastNoiseDouble noise = new FastNoiseDouble(seed);
            noise.setFrequency(1D);
            for (double reach : REACHES) {
                for (int sample = 0; sample < 40_000; sample++) {
                    double x = random.nextDouble(-reach, reach);
                    double y = sample % 9 == 0 ? x : sample % 11 == 0 ? Math.rint(x) : random.nextDouble(-reach, reach);
                    assertSame(referenceSimplex(seed, x, y), noise.GetSimplex(x, y), x, y, 0D);
                }
            }
            for (double x : SPECIAL) {
                for (double y : SPECIAL) {
                    assertSame(referenceSimplex(seed, x, y), noise.GetSimplex(x, y), x, y, 0D);
                }
            }
        }
    }

    @Test
    public void volumeSimplexMatchesTheBranchingReference() {
        SplittableRandom random = new SplittableRandom(4122026L);
        for (long seed : new long[]{0L, 1337L, -1L, Long.MIN_VALUE, Long.MAX_VALUE, 0x6A09E667F3BCC909L}) {
            FastNoiseDouble noise = new FastNoiseDouble(seed);
            noise.setFrequency(1D);
            for (double reach : REACHES) {
                for (int sample = 0; sample < 40_000; sample++) {
                    double x = random.nextDouble(-reach, reach);
                    double y = sample % 7 == 0 ? x : random.nextDouble(-reach, reach);
                    double z = sample % 5 == 0 ? y : sample % 11 == 0 ? x : random.nextDouble(-reach, reach);
                    assertSame(referenceSimplex(seed, x, y, z), noise.GetSimplex(x, y, z), x, y, z);
                }
            }
            for (double x : SPECIAL) {
                for (double y : SPECIAL) {
                    for (double z : SPECIAL) {
                        assertSame(referenceSimplex(seed, x, y, z), noise.GetSimplex(x, y, z), x, y, z);
                    }
                }
            }
        }
    }

    @Test
    public void undefinedCoordinatesStayUndefined() {
        FastNoiseDouble noise = new FastNoiseDouble(5L);
        assertEquals(Double.NaN, noise.GetSimplex(Double.NaN, 1D), 0D);
        assertEquals(Double.NaN, noise.GetSimplex(1D, Double.NaN, 2D), 0D);
    }

    private static void assertSame(double expected, double actual, double x, double y, double z) {
        if (Double.doubleToRawLongBits(expected) != Double.doubleToRawLongBits(actual)) {
            fail("expected " + expected + " but got " + actual + " at " + x + ", " + y + ", " + z);
        }
    }

    private static double referenceSimplex(long seed, double x, double y) {
        double t = (x + y) * F2;
        long i = (long) Math.floor(x + t);
        long j = (long) Math.floor(y + t);

        t = (i + j) * G2;
        double X0 = i - t;
        double Y0 = j - t;

        double x0 = x - X0;
        double y0 = y - Y0;

        long i1, j1;
        if (x0 > y0) {
            i1 = 1;
            j1 = 0;
        } else {
            i1 = 0;
            j1 = 1;
        }

        double x1 = x0 - i1 + G2;
        double y1 = y0 - j1 + G2;
        double x2 = x0 - 1 + (2 * G2);
        double y2 = y0 - 1 + (2 * G2);

        double n0, n1, n2;

        t = 0.5 - x0 * x0 - y0 * y0;
        if (t < 0)
            n0 = 0;
        else {
            t *= t;
            n0 = t * t * GradCoord2D(seed, i, j, x0, y0);
        }

        t = 0.5 - x1 * x1 - y1 * y1;
        if (t < 0)
            n1 = 0;
        else {
            t *= t;
            n1 = t * t * GradCoord2D(seed, i + i1, j + j1, x1, y1);
        }

        t = 0.5 - x2 * x2 - y2 * y2;
        if (t < 0)
            n2 = 0;
        else {
            t *= t;
            n2 = t * t * GradCoord2D(seed, i + 1, j + 1, x2, y2);
        }

        return 50 * (n0 + n1 + n2);
    }

    private static double referenceSimplex(long seed, double x, double y, double z) {
        double t = (x + y + z) * F3;
        long i = (long) Math.floor(x + t);
        long j = (long) Math.floor(y + t);
        long k = (long) Math.floor(z + t);

        t = (i + j + k) * G3;
        double x0 = x - (i - t);
        double y0 = y - (j - t);
        double z0 = z - (k - t);

        long i1, j1, k1;
        long i2, j2, k2;

        if (x0 >= y0) {
            if (y0 >= z0) {
                i1 = 1;
                j1 = 0;
                k1 = 0;
                i2 = 1;
                j2 = 1;
                k2 = 0;
            } else if (x0 >= z0) {
                i1 = 1;
                j1 = 0;
                k1 = 0;
                i2 = 1;
                j2 = 0;
                k2 = 1;
            } else // x0 < z0
            {
                i1 = 0;
                j1 = 0;
                k1 = 1;
                i2 = 1;
                j2 = 0;
                k2 = 1;
            }
        } else // x0 < y0
        {
            if (y0 < z0) {
                i1 = 0;
                j1 = 0;
                k1 = 1;
                i2 = 0;
                j2 = 1;
                k2 = 1;
            } else if (x0 < z0) {
                i1 = 0;
                j1 = 1;
                k1 = 0;
                i2 = 0;
                j2 = 1;
                k2 = 1;
            } else // x0 >= z0
            {
                i1 = 0;
                j1 = 1;
                k1 = 0;
                i2 = 1;
                j2 = 1;
                k2 = 0;
            }
        }

        double x1 = x0 - i1 + G3;
        double y1 = y0 - j1 + G3;
        double z1 = z0 - k1 + G3;
        double x2 = x0 - i2 + F3;
        double y2 = y0 - j2 + F3;
        double z2 = z0 - k2 + F3;
        double x3 = x0 + G33;
        double y3 = y0 + G33;
        double z3 = z0 + G33;

        double n0, n1, n2, n3;

        t = 0.6 - x0 * x0 - y0 * y0 - z0 * z0;
        if (t < 0)
            n0 = 0;
        else {
            t *= t;
            n0 = t * t * GradCoord3D(seed, i, j, k, x0, y0, z0);
        }

        t = 0.6 - x1 * x1 - y1 * y1 - z1 * z1;
        if (t < 0)
            n1 = 0;
        else {
            t *= t;
            n1 = t * t * GradCoord3D(seed, i + i1, j + j1, k + k1, x1, y1, z1);
        }

        t = 0.6 - x2 * x2 - y2 * y2 - z2 * z2;
        if (t < 0)
            n2 = 0;
        else {
            t *= t;
            n2 = t * t * GradCoord3D(seed, i + i2, j + j2, k + k2, x2, y2, z2);
        }

        t = 0.6 - x3 * x3 - y3 * y3 - z3 * z3;
        if (t < 0)
            n3 = 0;
        else {
            t *= t;
            n3 = t * t * GradCoord3D(seed, i + 1, j + 1, k + 1, x3, y3, z3);
        }

        return 32 * (n0 + n1 + n2 + n3);
    }

    private static double GradCoord2D(long seed, long x, long y, double xd, double yd) {
        long hash = seed;
        hash ^= X_PRIME * x;
        hash ^= Y_PRIME * y;

        hash = hash * hash * hash * 60493;
        hash = (hash >> 13) ^ hash;

        int gradientIndex = ((int) hash & 7) << 1;
        return (xd * GRAD_2D[gradientIndex]) + (yd * GRAD_2D[gradientIndex + 1]);
    }

    private static double GradCoord3D(long seed, long x, long y, long z, double xd, double yd, double zd) {
        long hash = seed;
        hash ^= X_PRIME * x;
        hash ^= Y_PRIME * y;
        hash ^= Z_PRIME * z;

        hash = hash * hash * hash * 60493;
        hash = (hash >> 13) ^ hash;

        int gradientIndex = ((int) (hash & 15)) * 3;
        return (xd * GRAD_3D[gradientIndex]) + (yd * GRAD_3D[gradientIndex + 1]) + (zd * GRAD_3D[gradientIndex + 2]);
    }
}
