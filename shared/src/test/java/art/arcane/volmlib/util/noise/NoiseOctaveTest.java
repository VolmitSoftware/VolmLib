package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.List;
import java.util.function.LongFunction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NoiseOctaveTest {
    private static final long SEED = 972453L;
    private static final double X = 37.219D;
    private static final double Y = -91.713D;
    private static final double Z = 152.875D;

    @Test
    public void simplexAndPerlinKeepFundamentalAndReduceDetailAmplitude() {
        for (boolean simplex : new boolean[]{false, true}) {
            NoiseGenerator noise = simplex ? new SimplexNoise(SEED) : new PerlinNoise(SEED);
            ((OctaveNoise) noise).setOctaves(3);
            FastNoiseDouble source = new FastNoiseDouble(new RNG(SEED).lmax());
            source.setLongerp(FastNoiseDouble.Longerp.Qulongic);
            for (int dimensions = 1; dimensions <= 3; dimensions++) {
                double expected = 0D;
                for (int octave = 0; octave < 3; octave++) {
                    double frequency = 1 << octave;
                    double sample;
                    if (dimensions == 3) {
                        sample = simplex ? source.GetSimplex(X * frequency, Y * frequency, Z * frequency)
                                : source.GetPerlin(X * frequency, Y * frequency, Z * frequency);
                    } else {
                        double second = dimensions == 1 ? 0D : Z * frequency;
                        sample = simplex ? source.GetSimplex(X * frequency, second)
                                : source.GetPerlin(X * frequency, second);
                    }
                    expected += sample / frequency;
                }
                expected /= 1.75D;
                double signed = switch (dimensions) {
                    case 1 -> noise.noiseSigned(X);
                    case 2 -> noise.noiseSigned(X, Z);
                    default -> noise.noiseSigned(X, Y, Z);
                };
                double unsigned = switch (dimensions) {
                    case 1 -> noise.noise(X);
                    case 2 -> noise.noise(X, Z);
                    default -> noise.noise(X, Y, Z);
                };
                assertEquals(expected, signed, 1E-15D);
                assertEquals(signed / 2D + 0.5D, unsigned, 0D);
            }
            assertEquals(noise.noise(X, 0D), noise.noise(X), 0D);
        }
    }

    @Test(timeout = 5000)
    public void octaveWrappersClampInvalidAndExcessiveCounts() {
        NoiseGenerator[] generators = {
                new SimplexNoise(SEED), new PerlinNoise(SEED), new FractalFBMSimplexNoise(SEED),
                new FractalBillowSimplexNoise(SEED), new CellularNoise(SEED),
                new FractalRigidMultiSimplexNoise(SEED), new CloverNoise(SEED), new HexagonNoise(SEED)
        };
        for (NoiseGenerator noise : generators) {
            OctaveNoise octaveNoise = (OctaveNoise) noise;
            octaveNoise.setOctaves(1);
            double minimum = noise.noise(X, Y, Z);
            octaveNoise.setOctaves(Integer.MIN_VALUE);
            assertEquals(minimum, noise.noise(X, Y, Z), 0D);
            octaveNoise.setOctaves(16);
            double maximum = noise.noise(X, Y, Z);
            octaveNoise.setOctaves(Integer.MAX_VALUE);
            assertEquals(maximum, noise.noise(X, Y, Z), 0D);
            assertTrue(Double.isFinite(maximum));
        }
    }

    @Test
    public void everyExtraOctaveAddsTheSameNoiseAtHalfTheSizeAndStrength() {
        List<LongFunction<NoiseGenerator>> noises = List.of(CellularNoise::new, CellHeightNoise::new, VascularNoise::new, GlobNoise::new,
                CloverNoise::new, PlateauNoise::new);
        for (LongFunction<NoiseGenerator> factory : noises) {
            NoiseGenerator plain = factory.apply(SEED);
            NoiseGenerator detailed = factory.apply(SEED);
            ((OctaveNoise) detailed).setOctaves(3);
            for (int step = 0; step < 64; step++) {
                double x = X + step * 3.17D;
                double z = Z - step * 1.91D;
                assertEquals((plain.noise(x, z) + plain.noise(2D * x, 2D * z) * 0.5D + plain.noise(4D * x, 4D * z) * 0.25D) / 1.75D,
                        detailed.noise(x, z), 1E-12D);
                assertEquals((plain.noise(x, Y, z) + plain.noise(2D * x, 2D * Y, 2D * z) * 0.5D + plain.noise(4D * x, 4D * Y, 4D * z) * 0.25D) / 1.75D,
                        detailed.noise(x, Y, z), 1E-12D);
            }
        }
    }

    @Test(timeout = 5000)
    public void rawFractalSamplersBoundOctaveWork() {
        FastNoiseDouble doubles = new FastNoiseDouble(SEED);
        FastNoise floats = new FastNoise((int) SEED);
        doubles.setFractalOctaves(16);
        floats.SetFractalOctaves(16);
        double expectedDouble = doubles.GetSimplexFractal(X, Y, Z);
        float expectedFloat = floats.GetSimplexFractal((float) X, (float) Y, (float) Z);
        doubles.setFractalOctaves(Long.MAX_VALUE);
        floats.SetFractalOctaves(Integer.MAX_VALUE);
        assertEquals(expectedDouble, doubles.GetSimplexFractal(X, Y, Z), 0D);
        assertEquals(expectedFloat, floats.GetSimplexFractal((float) X, (float) Y, (float) Z), 0D);
    }
}
