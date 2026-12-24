package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;

public class CNGSignedLeafTest {
    @Test
    public void plainSimplexMatchesTheCachedPathBits() {
        SplittableRandom random = new SplittableRandom(71L);
        for (int octaves : new int[]{1, 2, 5}) {
            for (double opacity : new double[]{1D, 0.4D}) {
                for (double scale : new double[]{1D, 0.013D, -2.5D}) {
                    CNG leaf = new CNG(new RNG(5L), new SimplexNoise(19L), opacity, octaves).scale(scale);
                    CNG cached = new CNG(new RNG(5L), new Indirect(new SimplexNoise(19L)), opacity, octaves).scale(scale);
                    for (int index = 0; index < 4000; index++) {
                        double reach = Math.scalb(1D, random.nextInt(26));
                        double x = coordinate(random, reach);
                        double y = coordinate(random, reach);
                        double z = coordinate(random, reach);
                        assertBits(cached.noiseFastSigned2D(x, z), leaf.noiseFastSigned2D(x, z));
                        assertBits(cached.noiseFastSigned3D(x, y, z), leaf.noiseFastSigned3D(x, y, z));
                    }
                }
            }
        }
    }

    @Test
    public void registeredSimplexMatchesTheCachedPathBits() {
        SplittableRandom random = new SplittableRandom(73L);
        CNG leaf = new CNG(new RNG(5L), NoiseType.SIMPLEX, 1D, 1).scale(0.7D);
        CNG cached = new CNG(new RNG(5L), new Indirect(leaf.getGen()), 1D, 1).scale(0.7D);
        for (int index = 0; index < 4000; index++) {
            double x = coordinate(random, 1 << 20);
            double y = coordinate(random, 512D);
            double z = coordinate(random, 1 << 20);
            assertBits(cached.noiseFastSigned2D(x, z), leaf.noiseFastSigned2D(x, z));
            assertBits(cached.noiseFastSigned3D(x, y, z), leaf.noiseFastSigned3D(x, y, z));
        }
    }

    @Test
    public void laterChangesLeaveTheLeafPath() {
        CNG leaf = new CNG(new RNG(5L), new SimplexNoise(19L), 1D, 1);
        CNG cached = new CNG(new RNG(5L), new Indirect(new SimplexNoise(19L)), 1D, 1);
        assertBits(cached.noiseFastSigned2D(3.25D, 9.5D), leaf.noiseFastSigned2D(3.25D, 9.5D));
        leaf.pow(2D);
        cached.pow(2D);
        assertBits(cached.noiseFastSigned2D(3.25D, 9.5D), leaf.noiseFastSigned2D(3.25D, 9.5D));
        leaf.pow(1D).fractureWith(new CNG(new RNG(7L), new SimplexNoise(23L), 1D, 1), 4D);
        cached.pow(1D).fractureWith(new CNG(new RNG(7L), new SimplexNoise(23L), 1D, 1), 4D);
        assertBits(cached.noiseFastSigned2D(3.25D, 9.5D), leaf.noiseFastSigned2D(3.25D, 9.5D));
        assertBits(cached.noiseFastSigned3D(3.25D, 1.5D, 9.5D), leaf.noiseFastSigned3D(3.25D, 1.5D, 9.5D));
    }

    private static double coordinate(SplittableRandom random, double reach) {
        double value = (random.nextDouble() * 2D - 1D) * reach;
        return random.nextInt(4) == 0 ? Math.rint(value) : value;
    }

    private static void assertBits(double expected, double actual) {
        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual));
    }

    private record Indirect(NoiseGenerator base) implements NoiseGenerator, OctaveNoise {
        @Override
        public double noise(double x) {
            return base.noise(x);
        }

        @Override
        public double noise(double x, double z) {
            return base.noise(x, z);
        }

        @Override
        public double noise(double x, double y, double z) {
            return base.noise(x, y, z);
        }

        @Override
        public double noiseSigned(double x, double z) {
            return base.noiseSigned(x, z);
        }

        @Override
        public double noiseSigned(double x, double y, double z) {
            return base.noiseSigned(x, y, z);
        }

        @Override
        public void setOctaves(int octaves) {
            ((OctaveNoise) base).setOctaves(octaves);
        }
    }
}
