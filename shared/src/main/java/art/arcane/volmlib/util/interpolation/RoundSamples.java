package art.arcane.volmlib.util.interpolation;

import art.arcane.volmlib.util.function.NoiseProvider;

/**
 * The points {@link InterpolationMethod#ROUND} averages: a triangular grid within a circle. The weight of a point falls
 * smoothly to 0 at the edge of the circle, so points enter and leave without a crease. The grid is turned by 15 degrees,
 * as far from the x and z axes as its three directions allow. Neighbouring places share most of their points.
 */
public final class RoundSamples {
    private static final double REACH = 3D;
    private static final double SPACING = 0.8D;
    private static final double ROW = Math.sqrt(3D) / 2D;
    private static final double COS = Math.cos(Math.PI / 12D);
    private static final double SIN = Math.sin(Math.PI / 12D);
    private static final double FARTHEST_CELL = 0x1p31;
    private static final int CAPACITY = ((int) (2D * REACH / SPACING) + 2) * ((int) (2D * REACH / (SPACING * ROW)) + 2);

    private final long[] cells = new long[CAPACITY];
    private final double[] along = new double[CAPACITY];
    private final double[] across = new double[CAPACITY];
    private final double[] weights = new double[CAPACITY];
    private int size;
    private double total;

    /** Replaces the points with those around a place. */
    public void around(double x, double z, double scale) {
        double reach = REACH * scale;
        double spacing = SPACING * scale;
        double height = ROW * spacing;
        double nearness = 1D / (reach * reach);
        double u = COS * x + SIN * z;
        double v = COS * z - SIN * x;
        size = 0;
        total = 0D;
        double farthest = FARTHEST_CELL * height;
        if (!(Math.abs(u) < farthest && Math.abs(v) < farthest)) {
            alone(u, v);
            return;
        }
        long lastRow = (long) Math.floor((v + reach) / height);
        for (long row = (long) Math.ceil((v - reach) / height); row <= lastRow; row++) {
            double rowV = row * height;
            double dv = rowV - v;
            double half = Math.sqrt(Math.max(0D, reach * reach - dv * dv));
            double shift = (row & 1L) * 0.5D;
            long lastColumn = (long) Math.floor((u + half) / spacing - shift);
            for (long column = (long) Math.ceil((u - half) / spacing - shift); column <= lastColumn; column++) {
                double columnU = (column + shift) * spacing;
                double du = columnU - u;
                double part = 1D - (du * du + dv * dv) * nearness;
                cells[size] = row << 32 | column & 0xFFFFFFFFL;
                along[size] = columnU;
                across[size] = rowV;
                weights[size] = part * part;
                total += weights[size++];
            }
        }
    }

    /** The place itself, where a grid of this scale has no numbers for its points. */
    private void alone(double u, double v) {
        cells[0] = 0L;
        along[0] = u;
        across[0] = v;
        weights[0] = 1D;
        total = 1D;
        size = 1;
    }

    public int size() {
        return size;
    }

    /** The same number for the same point of a scale: its row in the upper half, its column in the lower. */
    public long cell(int index) {
        return cells[index];
    }

    public double x(int index) {
        return COS * along[index] - SIN * across[index];
    }

    public double z(int index) {
        return COS * across[index] + SIN * along[index];
    }

    public double weight(int index) {
        return weights[index];
    }

    /** What the weights add up to. */
    public double total() {
        return total;
    }

    static double noise(double x, double z, double scale, NoiseProvider noise) {
        RoundSamples samples = new RoundSamples();
        samples.around(x, z, scale);
        double first = noise.noise(samples.x(0), samples.z(0));
        double sum = 0D;
        for (int index = 1; index < samples.size; index++) {
            sum += samples.weights[index] * (noise.noise(samples.x(index), samples.z(index)) - first);
        }
        return first + sum / samples.total;
    }

    static NoiseBounds bounds(double x, double z, double scale, NoiseBoundsProvider noise) {
        RoundSamples samples = new RoundSamples();
        samples.around(x, z, scale);
        NoiseBounds first = noise.noise(samples.x(0), samples.z(0));
        double min = 0D;
        double max = 0D;
        for (int index = 1; index < samples.size; index++) {
            NoiseBounds value = noise.noise(samples.x(index), samples.z(index));
            min += samples.weights[index] * (value.min() - first.min());
            max += samples.weights[index] * (value.max() - first.max());
        }
        return new NoiseBounds(first.min() + min / samples.total, first.max() + max / samples.total);
    }
}
