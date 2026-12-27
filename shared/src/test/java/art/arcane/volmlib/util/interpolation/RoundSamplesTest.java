package art.arcane.volmlib.util.interpolation;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RoundSamplesTest {
    private static final double SCALE = 52D;
    private static final double HILL = 150D;

    @Test
    public void aRoundHillHasTheSameProfileInEveryDirection() {
        double round = worstDifferenceBetweenDirections(InterpolationMethod.ROUND, RoundSamplesTest::hill);
        double starcast = worstDifferenceBetweenDirections(InterpolationMethod.BILINEAR_STARCAST_9, RoundSamplesTest::hill);

        assertTrue("round " + round + ", starcast " + starcast, round < 0.003D);
        assertTrue("round " + round + ", starcast " + starcast, round < starcast * 0.4D);
    }

    @Test
    public void aRoundBiomeGetsNearlyTheSameSlopeInEveryDirection() {
        double round = worstDifferenceBetweenDirections(InterpolationMethod.ROUND, RoundSamplesTest::biome);
        double starcast = worstDifferenceBetweenDirections(InterpolationMethod.BILINEAR_STARCAST_9, RoundSamplesTest::biome);

        assertTrue("round " + round + ", starcast " + starcast, round < starcast * 0.5D);
    }

    @Test
    public void theSlopeAcrossABorderHasNoJumps() {
        double coarse = largestSlopeChange(InterpolationMethod.ROUND, 0.25D);
        double fine = largestSlopeChange(InterpolationMethod.ROUND, 0.0625D);
        double creased = largestSlopeChange(InterpolationMethod.BILINEAR_STARCAST_9, 0.0625D);

        assertEquals("a smooth slope changes in proportion to the step", 0.25D, fine / coarse, 0.05D);
        assertTrue("round " + fine + ", starcast " + creased, fine < creased * 0.05D);
    }

    @Test
    public void theBlendIsAsWideAsTheBilinearStarcastOfTheSameScale() {
        assertEquals(1D, width(InterpolationMethod.ROUND) / width(InterpolationMethod.BILINEAR_STARCAST_9), 0.05D);
    }

    @Test
    public void aPlaceWithoutAGridStandsAlone() {
        RoundSamples samples = new RoundSamples();
        for (double far : new double[]{1E18D, -Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NaN}) {
            samples.around(far, 5D, SCALE);
            assertEquals(1, samples.size());
        }

        samples.around(100D, 5D, 0D);

        assertEquals(1, samples.size());
        assertEquals(100D, samples.x(0), 1E-9D);
        assertEquals(5D, samples.z(0), 1E-9D);
        assertEquals(1D, samples.weight(0), 0D);
    }

    @Test
    public void agreeingRangesComeBackExactly() {
        Random random = new Random(881L);
        for (int index = 0; index < 2_000; index++) {
            double minimum = random.nextGaussian() * 90D;
            double maximum = random.nextGaussian() * 90D;
            NoiseBounds bounds = IrisInterpolation.getNoiseBounds(InterpolationMethod.ROUND, random.nextInt(), random.nextInt(),
                    1D + random.nextDouble() * 200D, (x, z) -> new NoiseBounds(minimum, maximum));

            assertEquals(minimum, bounds.min(), 0D);
            assertEquals(maximum, bounds.max(), 0D);
        }
    }

    @Test
    public void positionsDependOnThePlaceAndNotOnTheValues() {
        Random random = new Random(5L);
        for (double scale : new double[]{1D, 7.75D, SCALE, 8192D}) {
            for (int index = 0; index < 200; index++) {
                double x = random.nextInt(60_000_000) - 30_000_000 + 0.25D * (index & 3);
                double z = random.nextInt(60_000_000) - 30_000_000;
                List<Double> first = positions(x, z, scale, new NoiseBounds(-1D, 1D));
                List<Double> second = positions(x, z, scale, new NoiseBounds(40D, 7D));

                assertEquals(first, second);
                assertTrue("lookups " + first.size() / 2, first.size() <= 2 * 56);
                for (int position = 0; position < first.size(); position += 2) {
                    double reach = Math.hypot(first.get(position) - x, first.get(position + 1) - z);
                    assertTrue(reach <= 3D * scale + 1E-6D);
                }
            }
        }
    }

    @Test
    public void theSpanHoldsEveryPointAndARowAndColumnTellItsPlace() {
        RoundSamples samples = new RoundSamples();
        for (double scale : new double[]{0.7D, 1D, 24D, 52D}) {
            for (int place = 0; place < 4000; place++) {
                double x = place * 37 % 911 * 4D - 1800D;
                double z = place * 53 % 787 * 4D - 1500D + (place % 3 == 0 ? 29_000_000D : 0D);
                samples.around(x, z, scale);
                assertTrue(samples.span(x, z, scale));
                assertEquals(samples.lastRow() - samples.firstRow() + 1L, samples.lines());
                int index = 0;
                for (int line = 0; line < samples.lines(); line++) {
                    long row = samples.firstRow() + line;
                    for (long column = samples.lineColumn(line); index < samples.lineEnd(line); index++, column++) {
                        assertTrue(column >= samples.firstColumn() && column <= samples.lastColumn());
                        assertEquals(samples.x(index), RoundSamples.x(row, column, scale), 0D);
                        assertEquals(samples.z(index), RoundSamples.z(row, column, scale), 0D);
                    }
                }
                assertEquals(samples.size(), index);
                assertTrue(samples.lastRow() - samples.firstRow() <= 9L);
                assertTrue(samples.lastColumn() - samples.firstColumn() <= 9L);
            }
        }
        assertFalse(samples.span(1E12D, 0D, 0.1D));
        assertFalse(samples.weigh(1E12D, 0D, 0.1D));
    }

    @Test
    public void weighingAPlaceAloneGivesTheWeightsOfItsPoints() {
        RoundSamples placed = new RoundSamples();
        RoundSamples weighed = new RoundSamples();
        for (int place = 0; place < 500; place++) {
            double x = place * 41D - 9000D;
            double z = 700D - place * 13D;
            placed.around(x, z, SCALE);
            assertTrue(weighed.weigh(x, z, SCALE));
            assertEquals(placed.size(), weighed.size());
            assertEquals(placed.total(), weighed.total(), 0D);
            for (int index = 0; index < placed.size(); index++) {
                double part = 1D - (Math.pow(placed.x(index) - x, 2D) + Math.pow(placed.z(index) - z, 2D)) / Math.pow(3D * SCALE, 2D);
                assertEquals(part * part, weighed.weight(index), 1E-9D);
            }
        }
    }

    @Test
    public void neighbouringPlacesShareTheirPositions() {
        List<Double> here = positions(-1204D, 88D, SCALE, new NoiseBounds(0D, 0D));
        List<Double> beside = positions(-1200D, 88D, SCALE, new NoiseBounds(0D, 0D));
        int shared = 0;
        for (int a = 0; a < here.size(); a += 2) {
            for (int b = 0; b < beside.size(); b += 2) {
                shared += here.get(a).equals(beside.get(b)) && here.get(a + 1).equals(beside.get(b + 1)) ? 1 : 0;
            }
        }

        assertTrue("shared " + shared + " of " + here.size() / 2, shared >= here.size() / 2 - 5);
    }

    private static double worstDifferenceBetweenDirections(InterpolationMethod method, NoiseBoundsProvider shape) {
        double worst = 0D;
        Random random = new Random(17L);
        for (int hill = 0; hill < 40; hill++) {
            double centerX = random.nextInt(4_000) - 2_000D;
            double centerZ = random.nextInt(4_000) - 2_000D;
            for (double distance = 0D; distance <= 2D * HILL; distance += 5D) {
                double lowest = Double.POSITIVE_INFINITY;
                double highest = Double.NEGATIVE_INFINITY;
                for (int degrees : new int[]{0, 30, 45}) {
                    double angle = Math.toRadians(degrees);
                    double height = IrisInterpolation.getNoiseBounds(method, centerX + distance * Math.cos(angle),
                            centerZ + distance * Math.sin(angle), SCALE, (x, z) -> shape.noise(x - centerX, z - centerZ)).max();
                    lowest = Math.min(lowest, height);
                    highest = Math.max(highest, height);
                }
                worst = Math.max(worst, highest - lowest);
            }
        }
        return worst;
    }

    private static NoiseBounds hill(double x, double z) {
        double part = Math.max(0D, 1D - (x * x + z * z) / (4D * HILL * HILL));
        return new NoiseBounds(0D, part * part);
    }

    private static NoiseBounds biome(double x, double z) {
        return new NoiseBounds(0D, x * x + z * z < HILL * HILL ? 1D : 0D);
    }

    private static double largestSlopeChange(InterpolationMethod method, double step) {
        double largest = 0D;
        double before = Double.NaN;
        double height = border(method, -200D);
        for (double x = -200D + step; x < 200D; x += step) {
            double next = border(method, x);
            double slope = (next - height) / step;
            if (!Double.isNaN(before)) {
                largest = Math.max(largest, Math.abs(slope - before));
            }
            before = slope;
            height = next;
        }
        return largest;
    }

    private static double width(InterpolationMethod method) {
        double total = 0D;
        for (int line = 0; line < 64; line++) {
            double z = line * 37D;
            for (double x = -400D; x < 400D; x += 0.5D) {
                double height = border(method, x, z);
                total += height > 0.1D && height < 0.9D ? 0.5D : 0D;
            }
        }
        return total;
    }

    private static double border(InterpolationMethod method, double x) {
        return border(method, x, 11.5D);
    }

    private static double border(InterpolationMethod method, double x, double z) {
        return IrisInterpolation.getNoiseBounds(method, x, z, SCALE,
                (sampleX, sampleZ) -> new NoiseBounds(0D, sampleX + 0.31D * sampleZ < 0D ? 0D : 1D)).max();
    }

    private static List<Double> positions(double x, double z, double scale, NoiseBounds value) {
        List<Double> positions = new ArrayList<>();
        IrisInterpolation.getNoiseBounds(InterpolationMethod.ROUND, x, z, scale, (sampleX, sampleZ) -> {
            positions.add(sampleX);
            positions.add(sampleZ);
            return value;
        });
        return positions;
    }
}
