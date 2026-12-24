package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.cache.FloatCache;
import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

public class CNGWarpChainTest {
    private static final int SAMPLES = 160;

    @Test
    public void everyReadPathFollowsTheGraphBitForBit() {
        SplittableRandom random = new SplittableRandom(401L);
        for (long seed = 1L; seed <= 4L; seed++) {
            List<CNG> graphs = graphs(seed);
            for (int graph = 0; graph < graphs.size(); graph++) {
                assertFollowsGraph("graph " + graph + " seed " + seed, graphs.get(graph), random);
            }
        }
    }

    @Test
    public void everyFractureIsReadOncePerAxis() {
        for (int levels = 1; levels <= 9; levels++) {
            AtomicInteger calls = new AtomicInteger();
            CNG noise = counted(levels, calls);
            int planarReads = 1 + (2 * levels);
            noise.noiseFast2D(1.25D, -3.75D);
            assertEquals(planarReads, calls.getAndSet(0));
            noise.noise(1.25D, -3.75D);
            assertEquals(planarReads, calls.getAndSet(0));
            noise.noiseFastSigned2D(1.25D, -3.75D);
            assertEquals(planarReads, calls.getAndSet(0));
            int volumeReads = planarReads + (2 * levels) - 1;
            noise.noiseFast3D(1.25D, 40D, -3.75D);
            assertEquals(volumeReads, calls.getAndSet(0));
            noise.noiseFastSigned3D(1.25D, 40D, -3.75D);
            assertEquals(volumeReads, calls.getAndSet(0));
            noise.noiseAxes2D(1.25D, -3.75D, new double[2]);
            assertEquals(planarReads + 1, calls.get());
        }
    }

    @Test
    public void changesBelowAReadNoiseAreSeenByTheNextRead() {
        SplittableRandom random = new SplittableRandom(402L);
        CNG noise = CNG.signature(new RNG(1337L));
        assertFollowsGraph("fresh", noise, random);
        noise.getFracture().zoom(2.1D).pow(1.37D);
        assertFollowsGraph("curve", noise, random);
        CNG innermost = innermost(noise);
        innermost.setGenerator(new SimplexNoise(19L));
        assertFollowsGraph("generator", noise, random);
        innermost.fractureWith(new CNG(new RNG(9L), NoiseType.PERLIN, 1D, 2), 12D);
        assertFollowsGraph("another level", noise, random);
        noise.getFracture().child(CNG.signature(new RNG(17L)));
        assertFollowsGraph("child", noise, random);
        noise.getFracture().setChildren(null);
        assertFollowsGraph("no child", noise, random);
    }

    @Test
    public void cachedAndCustomFracturesKeepTheirOwnReads() {
        CNG cached = CNG.signature(new RNG(1337L));
        FloatCache cells = new FloatCache(4, 4);
        for (int index = 0; index < 16; index++) {
            cells.set(index, 0.17F + index * 0.01F);
        }
        CNG outside = CNG.signature(new RNG(1337L));
        cached.getFracture().setCache(cells);
        double reach = cached.getFscale();
        double scale = cached.getEffectiveScale();
        double first = 1D + ((cells.get(2 * 4 + 1) - 0.5D) * reach);
        double second = 2D + ((WarpReference.noise(cached.getFracture().reseededForAxis(1), 1D, 2D) - 0.5D) * reach);
        assertBits("cached cell", cached.getGenerator().noise(first * scale, second * scale), cached.noiseFast2D(1D, 2D));
        assertBits("outside the cells", outside.noiseFast2D(91D, 2D), cached.noiseFast2D(91D, 2D));

        AtomicInteger calls = new AtomicInteger();
        CNG custom = CNG.signature(new RNG(1337L));
        custom.setFracture(new CNG(new RNG(9L)) {
            @Override
            public double noiseFast2D(double x, double z) {
                calls.incrementAndGet();
                return 0.75D;
            }
        });
        custom.noiseFast2D(12D, -8D);
        assertEquals(1, calls.get());
    }

    @Test
    public void aGeneratorMayReadAnotherWarpedNoise() {
        CNG inner = CNG.signature(new RNG(719L));
        CNG outer = CNG.signature(new RNG(1337L));
        CNG plain = CNG.signature(new RNG(1337L));
        outer.getFracture().setGenerator(new Reentrant(new SimplexNoise(5L), inner));
        plain.getFracture().setGenerator(new SimplexNoise(5L));
        SplittableRandom random = new SplittableRandom(403L);
        for (int sample = 0; sample < SAMPLES; sample++) {
            double x = coordinate(random);
            double y = coordinate(random);
            double z = coordinate(random);
            assertBits("2D", plain.noiseFast2D(x, z), outer.noiseFast2D(x, z));
            assertBits("3D", plain.noiseFast3D(x, y, z), outer.noiseFast3D(x, y, z));
        }
    }

    @Test
    public void aFailedReadLeavesNothingBehind() {
        CNG noise = CNG.signature(new RNG(1337L));
        CNG healthy = CNG.signature(new RNG(1337L));
        RuntimeException expected = new IllegalStateException("sample failed");
        AtomicInteger remaining = new AtomicInteger(3);
        SimplexNoise source = new SimplexNoise(5L);
        noise.getFracture().setGenerator(new Reentrant(source, null) {
            @Override
            public double noise(double x, double z) {
                if (remaining.decrementAndGet() == 0) {
                    throw expected;
                }
                return super.noise(x, z);
            }
        });
        healthy.getFracture().setGenerator(source);
        noise.noiseFast2D(8D, -3D);
        assertSame(expected, assertThrows(RuntimeException.class, () -> noise.noiseFast2D(8D, -3D)));
        assertBits("after a failure", healthy.noiseFast2D(8D, -3D), noise.noiseFast2D(8D, -3D));
    }

    @Test
    public void aNoiseThatBendsItselfIsRejected() {
        CNG noise = new CNG(new RNG(3L));
        noise.fractureWith(noise, 4D);
        assertThrows(IllegalStateException.class, () -> noise.noiseFast2D(1D, 2D));
    }

    private static List<CNG> graphs(long seed) {
        List<CNG> graphs = new ArrayList<>();
        graphs.add(CNG.signature(new RNG(seed)));
        graphs.add(CNG.signaturePerlin(new RNG(seed)).zoom(0.31D));
        graphs.add(CNG.signature(new RNG(seed), NoiseType.CELLULAR).zoom(2.7D));
        graphs.add(bent(seed, NoiseType.SIMPLEX, NoiseType.FRACTAL_BILLOW_SIMPLEX, 8, 0.2D, 1000D));
        graphs.add(bent(seed, NoiseType.PERLIN, NoiseType.FRACTAL_FBM_SIMPLEX, 3, 0.03D, 90D));
        graphs.add(bent(seed, NoiseType.SIMPLEX, NoiseType.VASCULAR, 1, 1D, 200D));
        graphs.add(bent(seed, NoiseType.CLOVER, NoiseType.PERLIN, 4, 0.6D, 35D));
        CNG faded = CNG.signature(new RNG(seed));
        faded.setFracture(new CNG(new RNG(seed + 4L), NoiseType.SIMPLEX, 0.4D, 2).scale(0.3D).fractureWith(faded.getFracture(), 55D));
        graphs.add(faded);
        CNG curved = CNG.signature(new RNG(seed));
        curved.getFracture().getFracture().pow(1.7D).up(0.02D).patch(0.9D);
        graphs.add(curved);
        CNG composed = CNG.signature(new RNG(seed));
        composed.getFracture().child(CNG.signature(new RNG(seed + 1L))).child(new CNG(new RNG(seed + 2L), NoiseType.PERLIN, 1D, 1));
        composed.getFracture().getFracture().injectWith(CNG.MAX).child(new CNG(new RNG(seed + 3L)));
        graphs.add(composed.pow(0.8D));
        graphs.add(CNG.signature(new RNG(seed), NoiseType.WHITE).fractureWith(new CNG(new RNG(seed), NoiseType.WHITE, 1D, 1), 8D));
        return graphs;
    }

    private static CNG bent(long seed, NoiseType type, NoiseType fracture, int octaves, double scale, double reach) {
        return new CNG(new RNG(seed), type, 1D, 1)
                .fractureWith(new CNG(new RNG(seed + 1L), fracture, 1D, octaves).scale(scale), reach);
    }

    private static CNG counted(int levels, AtomicInteger calls) {
        CNG noise = new CNG(new RNG(levels), new Counted(levels, calls), 1D, 1);
        CNG node = noise;
        for (int level = 0; level < levels; level++) {
            CNG fracture = new CNG(new RNG(50L + level), new Counted(50L + level, calls), 1D, 1).scale(0.4D);
            node.fractureWith(fracture, 17D);
            node = fracture;
        }
        return noise;
    }

    private static CNG innermost(CNG noise) {
        CNG node = noise;
        while (node.getFracture() != null) {
            node = node.getFracture();
        }
        return node;
    }

    private static void assertFollowsGraph(String label, CNG noise, SplittableRandom random) {
        double[] axes = new double[2];
        for (int sample = 0; sample < SAMPLES; sample++) {
            double x = coordinate(random);
            double y = coordinate(random);
            double z = coordinate(random);
            String at = label + " at " + x + ", " + y + ", " + z;
            double planar = WarpReference.noise(noise, x, z);
            assertBits(at, planar, noise.noise(x, z));
            assertBits(at, planar + 0D, noise.noiseFast2D(x, z) + 0D);
            noise.noiseAxes2D(x, z, axes);
            assertBits(at, planar + 0D, axes[0] + 0D);
            assertBits(at, WarpReference.noise(noise.reseededForAxis(1), x, z) + 0D, axes[1] + 0D);
            assertBits(at, WarpReference.signed(noise, x, z), noise.noiseFastSigned2D(x, z));
            double volume = WarpReference.noise(noise, x, y, z);
            assertBits(at, volume, noise.noise(x, y, z));
            assertBits(at, volume + 0D, noise.noiseFast3D(x, y, z) + 0D);
            double signed = WarpReference.signed(noise, x, y, z);
            assertBits(at, signed, noise.noiseSigned3D(x, y, z));
            assertBits(at, signed, noise.noiseFastSigned3D(x, y, z));
        }
    }

    private static double coordinate(SplittableRandom random) {
        return (random.nextDouble() - 0.5D) * Math.scalb(1D, random.nextInt(24));
    }

    private static void assertBits(String label, double expected, double actual) {
        assertEquals(label, Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual));
    }

    private static final class Counted extends SimplexNoise {
        private final AtomicInteger calls;

        private Counted(long seed, AtomicInteger calls) {
            super(seed);
            this.calls = calls;
        }

        @Override
        public double noise(double x, double z) {
            calls.incrementAndGet();
            return f(super.noiseSigned(x, z));
        }

        @Override
        public double noiseSigned(double x, double z) {
            calls.incrementAndGet();
            return super.noiseSigned(x, z);
        }

        @Override
        public double noise(double x, double y, double z) {
            calls.incrementAndGet();
            return f(super.noiseSigned(x, y, z));
        }

        @Override
        public double noiseSigned(double x, double y, double z) {
            calls.incrementAndGet();
            return super.noiseSigned(x, y, z);
        }
    }

    private static class Reentrant implements NoiseGenerator {
        private final NoiseGenerator source;
        private final CNG read;

        private Reentrant(NoiseGenerator source, CNG read) {
            this.source = source;
            this.read = read;
        }

        @Override
        public double noise(double x) {
            return noise(x, 0D);
        }

        @Override
        public double noise(double x, double z) {
            if (read != null) {
                read.noiseFast2D(z, x);
            }
            double value = source.noise(x, z);
            if (read != null) {
                read.noiseFast3D(z, x, value);
            }
            return value;
        }

        @Override
        public double noise(double x, double y, double z) {
            double value = source.noise(x, y, z);
            if (read != null) {
                read.noiseFast3D(z, y, value);
            }
            return value;
        }
    }
}
