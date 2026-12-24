package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AxisPairTest {
    private static final int SAMPLES = 6000;
    private static final NoiseType[] GRADIENT_NOISES = {
            NoiseType.SIMPLEX, NoiseType.PERLIN, NoiseType.FRACTAL_FBM_SIMPLEX, NoiseType.FRACTAL_BILLOW_SIMPLEX
    };

    @Test
    public void gradientNoisesShareTheirLatticeAndKeepEveryBit() {
        SplittableRandom random = new SplittableRandom(91L);
        for (NoiseType type : GRADIENT_NOISES) {
            for (int octaves : new int[]{1, 2, 3, 8, 9}) {
                CNG noise = new CNG(new RNG(random.nextLong()), type, 1D, octaves);
                NoiseGenerator first = noise.getGenerator();
                for (int axis = 1; axis <= 2; axis++) {
                    NoiseGenerator second = noise.reseededForAxis(axis).getGenerator();
                    AxisPair pair = AxisPair.of(first, second);
                    assertTrue(type + " with " + octaves + " octaves", pair.sharesLattice());
                    assertSameBits(type + " with " + octaves + " octaves", pair, first, second, random);
                }
            }
        }
    }

    @Test
    public void everyEasingKeepsEveryBit() {
        SplittableRandom random = new SplittableRandom(92L);
        for (FastNoiseDouble.Longerp easing : FastNoiseDouble.Longerp.values()) {
            PerlinNoise first = new PerlinNoise(random.nextLong());
            PerlinNoise second = new PerlinNoise(random.nextLong());
            first.getFastNoise().setLongerp(easing);
            second.getFastNoise().setLongerp(easing);
            first.setOctaves(3);
            second.setOctaves(3);
            OffsetNoiseGenerator moved = new OffsetNoiseGenerator(first, 8L);
            AxisPair pair = AxisPair.of(moved, moved.withBase(second));
            assertTrue(easing.toString(), pair.sharesLattice());
            assertSameBits(easing.toString(), pair, moved, moved.withBase(second), random);
        }
    }

    @Test
    public void otherNoisesAreReadOneByOne() {
        SplittableRandom random = new SplittableRandom(93L);
        for (NoiseType type : NoiseType.values()) {
            CNG noise = new CNG(new RNG(17L), type, 1D, 1);
            NoiseGenerator first = noise.getGenerator();
            NoiseGenerator second = noise.reseededForAxis(1).getGenerator();
            AxisPair pair = AxisPair.of(first, second);
            for (int sample = 0; sample < 40; sample++) {
                assertSampleBits(type.toString(), pair, first, second, coordinate(random), coordinate(random), coordinate(random));
            }
        }
    }

    @Test
    public void noisesWithDifferentSettingsDoNotShare() {
        OffsetNoiseGenerator simplex = new OffsetNoiseGenerator(new SimplexNoise(1L), 5L);
        SimplexNoise twoOctaves = new SimplexNoise(2L);
        twoOctaves.setOctaves(2);
        SimplexNoise wider = new SimplexNoise(2L);
        wider.getFastNoise().setFrequency(0.3D);
        assertTrue(AxisPair.of(simplex, simplex.withBase(new SimplexNoise(2L))).sharesLattice());
        assertFalse(AxisPair.of(simplex, new OffsetNoiseGenerator(new SimplexNoise(2L), 6L)).sharesLattice());
        assertFalse(AxisPair.of(simplex, simplex.withBase(twoOctaves)).sharesLattice());
        assertFalse(AxisPair.of(simplex, simplex.withBase(wider)).sharesLattice());
        assertFalse(AxisPair.of(simplex, simplex.withBase(new PerlinNoise(2L))).sharesLattice());
    }

    @Test
    public void axesOnOneLatticeAreIndependent() {
        SplittableRandom random = new SplittableRandom(94L);
        for (NoiseType type : GRADIENT_NOISES) {
            // Simplex noise is zero on every lattice corner, so its billow always has a low there.
            double allowed = type == NoiseType.FRACTAL_BILLOW_SIMPLEX ? 0.18D : 0.06D;
            for (long seed = 1L; seed <= 24L; seed++) {
                CNG noise = new CNG(new RNG(seed), type, 1D, 1);
                NoiseGenerator first = noise.getGenerator();
                for (int axis = 1; axis <= 2; axis++) {
                    NoiseGenerator second = noise.reseededForAxis(axis).getGenerator();
                    double correlation = correlation(first, second, random);
                    assertEquals(type + " axis " + axis + " seed " + seed, 0D, correlation, allowed);
                }
            }
        }
    }

    private static double correlation(NoiseGenerator first, NoiseGenerator second, SplittableRandom random) {
        double sumA = 0D;
        double sumB = 0D;
        double squareA = 0D;
        double squareB = 0D;
        double product = 0D;
        for (int sample = 0; sample < SAMPLES; sample++) {
            double x = random.nextDouble(-1.0E6D, 1.0E6D);
            double z = random.nextDouble(-1.0E6D, 1.0E6D);
            double a = first.noise(x, z);
            double b = second.noise(x, z);
            sumA += a;
            sumB += b;
            squareA += a * a;
            squareB += b * b;
            product += a * b;
        }
        double covariance = product - (sumA * sumB / SAMPLES);
        return covariance / Math.sqrt((squareA - (sumA * sumA / SAMPLES)) * (squareB - (sumB * sumB / SAMPLES)));
    }

    private static void assertSameBits(String label, AxisPair pair, NoiseGenerator first, NoiseGenerator second, SplittableRandom random) {
        for (int sample = 0; sample < SAMPLES; sample++) {
            assertSampleBits(label, pair, first, second, coordinate(random), coordinate(random), coordinate(random));
        }
        for (int step = -64; step <= 64; step++) {
            double edge = step * 25D;
            assertSampleBits(label, pair, first, second, edge, edge, -edge);
            assertSampleBits(label, pair, first, second, edge, 0D, 0D);
            assertSampleBits(label, pair, first, second, -0D, edge, edge);
        }
    }

    private static void assertSampleBits(String label, AxisPair pair, NoiseGenerator first, NoiseGenerator second, double x, double y, double z) {
        double[] a = new double[1];
        double[] b = new double[1];
        String at = label + " at " + x + ", " + y + ", " + z;
        pair.planar(x, z, false, a, b, 0);
        assertBits(at, first.noise(x, z), a[0]);
        assertBits(at, second.noise(x, z), b[0]);
        pair.planar(x, z, true, a, b, 0);
        assertBits(at, first.noiseSigned(x, z), a[0]);
        assertBits(at, second.noiseSigned(x, z), b[0]);
        pair.volume(x, y, z, false, a, b, 0);
        assertBits(at, first.noise(x, y, z), a[0]);
        assertBits(at, second.noise(x, y, z), b[0]);
        pair.volume(x, y, z, true, a, b, 0);
        assertBits(at, first.noiseSigned(x, y, z), a[0]);
        assertBits(at, second.noiseSigned(x, y, z), b[0]);
    }

    private static double coordinate(SplittableRandom random) {
        return (random.nextDouble() - 0.5D) * Math.scalb(1D, random.nextInt(27));
    }

    private static void assertBits(String label, double expected, double actual) {
        assertEquals(label, Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual));
    }
}
