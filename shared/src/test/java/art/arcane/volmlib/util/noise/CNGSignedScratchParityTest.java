package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CNGSignedScratchParityTest {
    private static final long[] SEEDS = {1L, 17L, 0x5DEECE66DL, -42L, 913_377L, Long.MIN_VALUE + 3L};
    private static final int CONFIGS = 7;
    private static final int COORDINATES = 384;
    private static final int WORKERS = 64;
    private static final long[] DIGESTS_2D = {-3417175638299397212L, -4658933908867944448L,
            -4517482297874684500L, 719244811956255786L, -2445045839758529774L,
            2423541605977350577L, 276922482997763389L};
    private static final long[] DIGESTS_3D = {5289372697202074397L, 516318240549221152L,
            -7653857045838700570L, 333597776620895807L, -417085948734823542L,
            8446418296979716728L, -3487423813780187960L};

    @Test
    public void serialSamplesMatchPinnedDigests() {
        long[] digests2D = new long[CONFIGS];
        long[] digests3D = new long[CONFIGS];
        for (int config = 0; config < CONFIGS; config++) {
            long digest2D = 0L;
            long digest3D = 0L;
            for (long seed : SEEDS) {
                CNG noise = create(config, seed);
                for (int pass = 0; pass < 2; pass++) {
                    for (int index = 0; index < COORDINATES; index++) {
                        digest2D = mix(digest2D, noise.noiseFastSigned2D(x(index), z(index)));
                        digest3D = mix(digest3D, noise.noiseFastSigned3D(x(index), y(index), z(index)));
                    }
                }
            }
            digests2D[config] = digest2D;
            digests3D[config] = digest3D;
        }
        String report = "2D=" + Arrays.toString(digests2D) + " 3D=" + Arrays.toString(digests3D);
        assertArrayEquals(report, DIGESTS_2D, digests2D);
        assertArrayEquals(report, DIGESTS_3D, digests3D);
    }

    @Test(timeout = 120000L)
    public void concurrentSamplesOnSharedGraphsMatchSerialSamples() throws Exception {
        int graphs = CONFIGS * SEEDS.length;
        CNG[] shared = new CNG[graphs];
        double[][] expected2D = new double[graphs][COORDINATES];
        double[][] expected3D = new double[graphs][COORDINATES];
        for (int graph = 0; graph < graphs; graph++) {
            int config = graph % CONFIGS;
            long seed = SEEDS[graph / CONFIGS];
            shared[graph] = create(config, seed);
            CNG reference = create(config, seed);
            for (int index = 0; index < COORDINATES; index++) {
                expected2D[graph][index] = reference.noiseFastSigned2D(x(index), z(index));
                expected3D[graph][index] = reference.noiseFastSigned3D(x(index), y(index), z(index));
            }
        }

        ExecutorService executor = Executors.newFixedThreadPool(WORKERS);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>(WORKERS);
            for (int worker = 0; worker < WORKERS; worker++) {
                int order = worker;
                futures.add(executor.submit(() -> {
                    start.await();
                    int checked = 0;
                    for (int pass = 0; pass < 3; pass++) {
                        for (int step = 0; step < graphs; step++) {
                            int graph = (step * 5 + order + pass) % graphs;
                            for (int offset = 0; offset < COORDINATES; offset++) {
                                int index = (offset * 7 + order * 13 + pass) % COORDINATES;
                                assertBits(expected2D[graph][index], shared[graph].noiseFastSigned2D(x(index), z(index)));
                                assertBits(expected3D[graph][index],
                                        shared[graph].noiseFastSigned3D(x(index), y(index), z(index)));
                                checked += 2;
                            }
                        }
                    }
                    return checked;
                }));
            }
            start.countDown();
            int checked = 0;
            for (Future<Integer> future : futures) {
                checked += future.get(100L, TimeUnit.SECONDS);
            }
            assertEquals(WORKERS * 3 * graphs * COORDINATES * 2, checked);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10L, TimeUnit.SECONDS));
        }
    }

    static CNG create(int config, long seed) {
        RNG rng = new RNG(seed);
        return switch (config) {
            case 0 -> new CNG(rng, new SimplexNoise(seed), 1D, 1).scale(0.031D);
            case 1 -> new CNG(rng.nextParallelRNG(133), NoiseType.SIMPLEX, 1D, 1).fractureWith(CNG.signature(rng.nextParallelRNG(4956)), 93);
            case 2 -> chain(seed, false, 4);
            case 3 -> chain(seed, true, 3);
            case 4 -> chain(seed, false, 2).scale(0.07D);
            case 5 -> new CNG(rng, NoiseType.SIMPLEX, 0.6D, 3).scale(0.05D)
                    .fractureWith(new CNG(rng.nextParallelRNG(9), NoiseType.SIMPLEX, 1D, 2).scale(0.11D), 12D);
            default -> new CNG(rng, NoiseType.SIMPLEX, 1D, 2).scale(0.02D).pow(2D)
                    .fractureWith(new CNG(rng.nextParallelRNG(4), 1D, 1).scale(0.09D), 18D);
        };
    }

    private static CNG chain(long seed, boolean subclassFracture, int depth) {
        CNG root = new CNG(new RNG(seed), new SimplexNoise(seed), 1D, 1);
        CNG current = root;
        for (int level = 0; level < depth; level++) {
            long fractureSeed = seed * 31L + level;
            NoiseGenerator source = new SimplexNoise(fractureSeed);
            CNG fracture = subclassFracture && level == 1
                    ? new SubclassCNG(new RNG(fractureSeed), source)
                    : new CNG(new RNG(fractureSeed), source, 1D, 1);
            current.fractureWith(fracture.scale(0.04D + level * 0.01D), 9D - level);
            current = fracture;
        }
        return root;
    }

    static double x(int index) {
        return index % 3 == 0 ? (index % 24) * 4D - 40D : index * 1.37D - 211.5D;
    }

    static double y(int index) {
        return index % 3 == 0 ? (index / 24) * 4D - 64D : index * -0.61D + 40.25D;
    }

    static double z(int index) {
        return index % 3 == 0 ? (index / 24) * 4D + 900D : index * 0.29D - 7.75D;
    }

    static long mix(long digest, double value) {
        long hash = (digest ^ Double.doubleToRawLongBits(value)) * 0x9E3779B97F4A7C15L;
        return hash ^ (hash >>> 29);
    }

    private static void assertBits(double expected, double actual) {
        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual));
    }

    private static final class SubclassCNG extends CNG {
        private SubclassCNG(RNG random, NoiseGenerator source) {
            super(random, source, 1D, 1);
        }
    }
}
