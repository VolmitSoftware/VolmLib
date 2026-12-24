package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The lattice hash gives a point and its mirror image related values, so no world may contain both. */
public class NoiseMirrorTest {
    private static final int SEEDS = 200;
    private static final int POINTS = 120;
    private static final double WORLD_BORDER = 30_000_000D;
    private static final double[][] MIRRORS = {{-1D, -1D}, {-1D, 1D}, {1D, -1D}};
    /** Every cell of these is symmetric in itself. */
    private static final Set<NoiseType> SYMMETRIC_MOTIFS = EnumSet.of(NoiseType.SIERPINSKI_TRIANGLE, NoiseType.SCALES, NoiseType.CHLADNI,
            NoiseType.TRUCHET, NoiseType.KALEIDOSCOPE, NoiseType.MENGER_SPONGE, NoiseType.CIRCUIT);

    @Test
    public void everyWorldLiesOnOneSideOfTheLatticeOrigin() {
        for (NoiseType type : NoiseType.values()) {
            for (long seed = 0L; seed < 500L; seed++) {
                OffsetNoiseGenerator noise = (OffsetNoiseGenerator) type.create(new RNG(seed).lmax());
                double border = WORLD_BORDER * type.getCoordinateScale();
                assertTrue(type + " " + noise.getOffsetX(), noise.getOffsetX() > border);
                assertTrue(type + " " + noise.getOffsetZ(), noise.getOffsetZ() > border);
            }
        }
    }

    @Test
    public void mirroredPointsAreUnrelatedAroundTheSpawn() {
        List<String> failures = new ArrayList<>();
        for (NoiseType type : NoiseType.values()) {
            if (type == NoiseType.FLAT || SYMMETRIC_MOTIFS.contains(type)) {
                continue;
            }
            check(failures, type.name(), type.getCoordinateScale(), seed -> type.create(new RNG(seed).lmax()));
        }
        assertTrue(String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void cellGeneratorHasNoMirrorAtTheSpawn() {
        List<String> failures = new ArrayList<>();
        check(failures, "value", 1D, seed -> planar(seed, false));
        check(failures, "distance", 1D, seed -> planar(seed, true));
        assertTrue(String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void farOffsetsKeepSubBlockPrecision() {
        for (NoiseType type : NoiseType.values()) {
            OffsetNoiseGenerator noise = (OffsetNoiseGenerator) type.create(1337L);
            double x = WORLD_BORDER * type.getCoordinateScale();
            double step = type.getCoordinateScale() / 1024D;
            assertEquals(type.name(), step, (x + step + noise.getOffsetX()) - (x + noise.getOffsetX()), step * 0.01D);
        }
    }

    private static void check(List<String> failures, String name, double scale, NoiseFactory factory) {
        for (boolean volume : new boolean[]{false, true}) {
            double[] values = new double[SEEDS * POINTS];
            double[] elsewhere = new double[SEEDS * POINTS];
            double[][] mirrored = new double[MIRRORS.length][SEEDS * POINTS];
            for (int seed = 0; seed < SEEDS; seed++) {
                NoiseGenerator noise = factory.create(seed * 77L);
                SplittableRandom random = new SplittableRandom(seed);
                for (int point = 0; point < POINTS; point++) {
                    double x = Math.rint(random.nextDouble(-2000D, 2000D)) * scale;
                    double y = Math.rint(random.nextDouble(-300D, 300D)) * scale;
                    double z = Math.rint(random.nextDouble(-2000D, 2000D)) * scale;
                    int index = seed * POINTS + point;
                    values[index] = volume ? noise.noise(x, y, z) : noise.noise(x, z);
                    double farX = Math.rint(random.nextDouble(5000D, 50_000D)) * scale;
                    double farZ = Math.rint(random.nextDouble(5000D, 50_000D)) * scale;
                    elsewhere[index] = volume ? noise.noise(farX, y, farZ) : noise.noise(farX, farZ);
                    for (int mirror = 0; mirror < MIRRORS.length; mirror++) {
                        double mirrorX = x * MIRRORS[mirror][0];
                        double mirrorZ = z * MIRRORS[mirror][1];
                        mirrored[mirror][index] = volume ? noise.noise(mirrorX, y, mirrorZ) : noise.noise(mirrorX, mirrorZ);
                    }
                }
            }
            double unrelated = correlation(values, elsewhere);
            for (int mirror = 0; mirror < MIRRORS.length; mirror++) {
                double related = correlation(values, mirrored[mirror]);
                if (Math.abs(related - unrelated) > 0.05D) {
                    failures.add(name + (volume ? " 3D" : " 2D") + " mirror " + mirror + ": " + related + ", unrelated points " + unrelated);
                }
            }
        }
    }

    private static NoiseGenerator planar(long seed, boolean distance) {
        CellGenerator cells = new CellGenerator(new RNG(seed));
        cells.setShuffle(0D);
        return new NoiseGenerator() {
            @Override
            public double noise(double x) {
                return noise(x, 0D);
            }

            @Override
            public double noise(double x, double z) {
                return distance ? cells.getDistance(x, z) : cells.getValue(x, z, 1000);
            }

            @Override
            public double noise(double x, double y, double z) {
                return distance ? cells.getDistance(x, y, z) : cells.getValue(x, y, z, 1000);
            }
        };
    }

    private static double correlation(double[] first, double[] second) {
        double meanFirst = 0D;
        double meanSecond = 0D;
        for (int index = 0; index < first.length; index++) {
            meanFirst += first[index] / first.length;
            meanSecond += second[index] / second.length;
        }
        double product = 0D;
        double squareFirst = 0D;
        double squareSecond = 0D;
        for (int index = 0; index < first.length; index++) {
            double a = first[index] - meanFirst;
            double b = second[index] - meanSecond;
            product += a * b;
            squareFirst += a * a;
            squareSecond += b * b;
        }
        return product / Math.sqrt(squareFirst * squareSecond);
    }
}
