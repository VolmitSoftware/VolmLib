package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.LongFunction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Two seeds have to give two layouts. The lattice hashes read the low seed bits, so a seed must be random there too. */
public class NoiseSeedVarietyTest {
    private static final int SEEDS = 4000;
    private static final int POINTS = 24;
    private static final double TOLERANCE = 0.02D;

    @Test
    public void everyClassicNoiseHasAsManyLayoutsAsFullRandomSeeds() {
        double[][] points = points();
        int gradients = layouts(points, fullSeeds(FastNoiseDouble::GetSimplex));
        assertTrue("reference layouts " + gradients, gradients > SEEDS * 0.95D);
        for (Map.Entry<String, LongFunction<NoiseGenerator>> noise : noises().entrySet()) {
            int layouts = layouts(points, noise.getValue());
            assertTrue(noise.getKey() + " has " + layouts + " layouts for " + SEEDS + " seeds, full random seeds give " + gradients,
                    layouts >= gradients * (1D - TOLERANCE));
        }
    }

    @Test
    public void everyBitOfAFullSeedIsRandom() {
        // Spread seeds: java.util.Random gives neighbouring small seeds the same top bits in its first value.
        SplittableRandom random = new SplittableRandom(79L);
        int[] ones = new int[Long.SIZE];
        for (int seed = 0; seed < SEEDS; seed++) {
            long value = new RNG(random.nextLong()).lmax();
            for (int bit = 0; bit < Long.SIZE; bit++) {
                ones[bit] += (int) (value >>> bit) & 1;
            }
        }
        for (int bit = 0; bit < Long.SIZE; bit++) {
            assertEquals("bit " + bit, 0.5D, ones[bit] / (double) SEEDS, 0.04D);
        }
    }

    private static Map<String, LongFunction<NoiseGenerator>> noises() {
        Map<String, LongFunction<NoiseGenerator>> noises = new LinkedHashMap<>();
        noises.put("simplex", SimplexNoise::new);
        noises.put("perlin", PerlinNoise::new);
        noises.put("cellular", CellularNoise::new);
        noises.put("cell height", CellHeightNoise::new);
        noises.put("vascular", VascularNoise::new);
        noises.put("glob", GlobNoise::new);
        noises.put("fbm", FractalFBMSimplexNoise::new);
        noises.put("billow", FractalBillowSimplexNoise::new);
        noises.put("rigid", FractalRigidMultiSimplexNoise::new);
        noises.put("hexagon", HexagonNoise::new);
        noises.put("hex james", HexJamesNoise::new);
        noises.put("hex random size", HexRandomSizeNoise::new);
        noises.put("sierpinski", SierpinskiTriangleNoise::new);
        noises.put("cell generator", CellReader::new);
        noises.put("white from a style seed", seed -> new WhiteNoise(new RNG(seed).lmax()));
        return noises;
    }

    private static LongFunction<NoiseGenerator> fullSeeds(LatticeReader reader) {
        SplittableRandom random = new SplittableRandom(77L);
        return ignored -> {
            FastNoiseDouble noise = new FastNoiseDouble(random.nextLong());
            return new Planar() {
                @Override
                public double noise(double x, double z) {
                    return reader.read(noise, x, z);
                }
            };
        };
    }

    private static int layouts(double[][] points, LongFunction<NoiseGenerator> noises) {
        Set<Long> layouts = new HashSet<>();
        for (int seed = 0; seed < SEEDS; seed++) {
            NoiseGenerator noise = noises.apply(seed);
            long fingerprint = 1125899906842597L;
            for (double[] point : points) {
                fingerprint = 31L * fingerprint + Double.doubleToLongBits(noise.noise(point[0], point[1]));
            }
            layouts.add(fingerprint);
        }
        return layouts.size();
    }

    private static double[][] points() {
        SplittableRandom random = new SplittableRandom(78L);
        double[][] points = new double[POINTS][];
        for (int point = 0; point < POINTS; point++) {
            points[point] = new double[]{random.nextDouble(-200_000D, 200_000D), random.nextDouble(-200_000D, 200_000D)};
        }
        return points;
    }

    @FunctionalInterface
    private interface LatticeReader {
        double read(FastNoiseDouble noise, double x, double z);
    }

    private abstract static class Planar implements NoiseGenerator {
        @Override
        public double noise(double x) {
            return noise(x, 0D);
        }

        @Override
        public double noise(double x, double y, double z) {
            return noise(x, z);
        }
    }

    private static final class CellReader extends Planar {
        private final CellGenerator cells;

        private CellReader(long seed) {
            cells = new CellGenerator(new RNG(seed));
            cells.setShuffle(0D);
        }

        @Override
        public double noise(double x, double z) {
            return cells.getValue(x, z, 1000);
        }
    }
}
