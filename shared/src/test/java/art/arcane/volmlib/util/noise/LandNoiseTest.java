package art.arcane.volmlib.util.noise;

import org.junit.Test;

import java.util.SplittableRandom;
import java.util.function.LongFunction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class LandNoiseTest {
    private static final Shape[] SHAPES = {
            new Shape("plateau", PlateauNoise::new, 0.55D, 0.72D),
            new Shape("terrace", TerraceNoise::new, 0.65D, 0.88D),
            new Shape("alpine", AlpineNoise::new, 0D, 0.05D),
            new Shape("eroded", ErodedNoise::new, 0D, 0.05D),
            new Shape("karst", KarstNoise::new, 0.72D, 0.88D),
            new Shape("mounds", MoundsNoise::new, 0.35D, 0.6D),
            new Shape("plates", PlatesNoise::new, 0D, 0.05D),
            new Shape("ravine", RavineNoise::new, 0.5D, 0.7D),
            new Shape("cuesta", CuestaNoise::new, 0D, 0.05D),
            new Shape("drumlins", DrumlinsNoise::new, 0.3D, 0.6D),
            new Shape("basin", BasinNoise::new, 0.2D, 0.42D),
            new Shape("sinkholes", SinkholesNoise::new, 0.8D, 0.97D),
            new Shape("braided", BraidedNoise::new, 0.55D, 0.85D),
            new Shape("ranges", RangesNoise::new, 0.25D, 0.5D),
            new Shape("polygons", PolygonsNoise::new, 0.65D, 0.9D),
            new Shape("columns", ColumnsNoise::new, 0.85D, 0.96D),
            new Shape("sastrugi", SastrugiNoise::new, 0D, 0.08D),
            new Shape("faults", FaultsNoise::new, 0.68D, 0.92D),
            new Shape("atolls", AtollsNoise::new, 0.45D, 0.75D),
            new Shape("patches", PatchesNoise::new, 0.65D, 0.9D),
            new Shape("veins", VeinsNoise::new, 0.65D, 0.92D),
            new Shape("ledges", LedgesNoise::new, 0.7D, 0.95D)
    };

    @Test
    public void shapesStayInTheUnitRangeAtEveryOctaveCountAndWorldEdge() {
        SplittableRandom random = new SplittableRandom(1337L);
        for (Shape shape : SHAPES) {
            for (long seed : new long[]{0L, 1337L, Long.MIN_VALUE, Long.MAX_VALUE}) {
                NoiseGenerator noise = shape.factory().apply(seed);
                for (int octaves : new int[]{1, 3, 16}) {
                    ((OctaveNoise) noise).setOctaves(octaves);
                    for (int sample = 0; sample < 4096; sample++) {
                        double reach = sample % 2 == 0 ? 40D : 30_000_000D / 64D;
                        double x = random.nextDouble(-reach, reach);
                        double y = random.nextDouble(-32D, 32D);
                        double z = random.nextDouble(-reach, reach);
                        assertUnit(shape, noise.noise(x));
                        assertUnit(shape, noise.noise(x, z));
                        assertUnit(shape, noise.noise(x, y, z));
                    }
                }
            }
        }
    }

    @Test
    public void shapesUseMostOfTheUnitRange() {
        for (Shape shape : SHAPES) {
            NoiseGenerator noise = shape.factory().apply(4711L);
            SplittableRandom random = new SplittableRandom(3L);
            double lowest = 1D;
            double highest = 0D;
            for (int sample = 0; sample < 60_000; sample++) {
                double value = noise.noise(random.nextDouble(-900D, 900D), random.nextDouble(-900D, 900D));
                lowest = Math.min(lowest, value);
                highest = Math.max(highest, value);
            }
            assertTrue(shape.name() + " starts at " + lowest, lowest < 0.12D);
            assertTrue(shape.name() + " ends at " + highest, highest > 0.88D);
        }
    }

    @Test
    public void levelGroundIsExactlyLevel() {
        double step = 0.5D / 64D;
        for (Shape shape : SHAPES) {
            NoiseGenerator noise = shape.factory().apply(99L);
            SplittableRandom random = new SplittableRandom(11L);
            int level = 0;
            int samples = 40_000;
            for (int sample = 0; sample < samples; sample++) {
                double x = random.nextDouble(-900D, 900D);
                double z = random.nextDouble(-900D, 900D);
                double value = noise.noise(x, z);
                if (value == noise.noise(x + step, z) && value == noise.noise(x, z + step)) {
                    level++;
                }
            }
            double share = level / (double) samples;
            assertTrue(shape.name() + " is level on " + share, share >= shape.leastLevel() && share <= shape.mostLevel());
        }
    }

    @Test
    public void sameSeedRepeatsAndOtherSeedsAndHeightsDiffer() {
        for (Shape shape : SHAPES) {
            NoiseGenerator noise = shape.factory().apply(1337L);
            NoiseGenerator same = shape.factory().apply(1337L);
            NoiseGenerator other = shape.factory().apply(1337L + (1L << 32));
            double seedDifference = 0D;
            double heightDifference = 0D;
            for (int sample = 0; sample < 2048; sample++) {
                double x = sample * 0.173D - 80D;
                double z = sample * -0.193D + 70D;
                assertEquals(shape.name(), noise.noise(x, z), same.noise(x, z), 0D);
                assertEquals(shape.name(), noise.noise(x, 0.371D, z), same.noise(x, 0.371D, z), 0D);
                seedDifference += Math.abs(noise.noise(x, z) - other.noise(x, z));
                heightDifference += Math.abs(noise.noise(x, 0.371D, z) - noise.noise(x, 1.891D, z));
            }
            assertTrue(shape.name(), seedDifference > 40D);
            assertTrue(shape.name(), heightDifference > 40D);
        }
    }

    @Test
    public void karstTowersFormGroupsWithOpenGroundBetween() {
        double side = 3D;
        int steps = 24;
        for (long seed : new long[]{5L, 1337L, 90210L}) {
            NoiseGenerator noise = new KarstNoise(seed);
            int sparse = 0;
            int crowded = 0;
            int windows = 900;
            for (int window = 0; window < windows; window++) {
                double startX = window % 30 * side * 2D - 90D;
                double startZ = window / 30 * side * 2D - 90D;
                int covered = 0;
                for (int sample = 0; sample < steps * steps; sample++) {
                    if (noise.noise(startX + sample % steps * side / steps, startZ + sample / steps * side / steps) > 0D) {
                        covered++;
                    }
                }
                double share = covered / (double) (steps * steps);
                sparse += share < 0.2D ? 1 : 0;
                crowded += share > 0.3D ? 1 : 0;
            }
            assertTrue(seed + " has " + sparse + " sparse windows", sparse > windows / 8);
            assertTrue(seed + " has " + crowded + " crowded windows", crowded > windows / 20);
        }
    }

    private static void assertUnit(Shape shape, double value) {
        assertTrue(shape.name() + " produced " + value, value >= 0D && value <= 1D);
    }

    private record Shape(String name, LongFunction<NoiseGenerator> factory, double leastLevel, double mostLevel) {
    }
}
