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
    private static final int ROWS = (int) (2D * REACH / (SPACING * ROW)) + 2;
    private static final int CAPACITY = ((int) (2D * REACH / SPACING) + 2) * ROWS;

    private final double[] along = new double[CAPACITY];
    private final double[] across = new double[CAPACITY];
    private final double[] weights = new double[CAPACITY];
    private final long[] lineColumns = new long[ROWS];
    private final int[] lineEnds = new int[ROWS];
    private int lines;
    private int size;
    private double total;
    private long firstRow;
    private long lastRow;
    private long firstColumn;
    private long lastColumn;

    /** Replaces the points with those around a place. */
    public void around(double x, double z, double scale) {
        if (!weigh(x, z, scale)) {
            alone(x, z);
            return;
        }
        double spacing = SPACING * scale;
        double height = ROW * spacing;
        int point = 0;
        for (int line = 0; line < lines; line++) {
            long row = firstRow + line;
            double shift = shift(row);
            for (long column = lineColumns[line]; point < lineEnds[line]; column++) {
                along[point] = (column + shift) * spacing;
                across[point++] = row * height;
            }
        }
    }

    /**
     * Weighs the points around a place row by row, without their places.
     *
     * @return false where a grid of this scale has no numbers for its points
     */
    public boolean weigh(double x, double z, double scale) {
        if (!span(x, z, scale)) {
            return false;
        }
        double reach = REACH * scale;
        double spacing = SPACING * scale;
        double height = ROW * spacing;
        double nearness = 1D / (reach * reach);
        double u = COS * x + SIN * z;
        double v = COS * z - SIN * x;
        int point = 0;
        double sum = 0D;
        lines = 0;
        for (long row = firstRow; row <= lastRow; row++) {
            double dv = row * height - v;
            double half = Math.sqrt(Math.max(0D, reach * reach - dv * dv));
            double shift = shift(row);
            long last = (long) Math.floor((u + half) / spacing - shift);
            long column = (long) Math.ceil((u - half) / spacing - shift);
            lineColumns[lines] = column;
            for (; column <= last; column++) {
                double du = (column + shift) * spacing - u;
                double part = 1D - (du * du + dv * dv) * nearness;
                double weight = part * part;
                weights[point++] = weight;
                sum += weight;
            }
            lineEnds[lines++] = point;
        }
        size = point;
        total = sum;
        return true;
    }

    /**
     * Finds the rows and columns that hold the points around a place, without the points.
     *
     * @return false where a grid of this scale has no numbers for its points
     */
    public boolean span(double x, double z, double scale) {
        double reach = REACH * scale;
        double spacing = SPACING * scale;
        double height = ROW * spacing;
        double u = COS * x + SIN * z;
        double v = COS * z - SIN * x;
        double farthest = FARTHEST_CELL * height;
        if (!(Math.abs(u) < farthest && Math.abs(v) < farthest)) {
            return false;
        }
        firstRow = (long) Math.ceil((v - reach) / height);
        lastRow = (long) Math.floor((v + reach) / height);
        firstColumn = (long) Math.ceil((u - reach) / spacing - 0.5D);
        lastColumn = (long) Math.floor((u + reach) / spacing);
        return true;
    }

    public long firstRow() {
        return firstRow;
    }

    public long lastRow() {
        return lastRow;
    }

    public long firstColumn() {
        return firstColumn;
    }

    public long lastColumn() {
        return lastColumn;
    }

    /** How many rows were weighed, from {@link #firstRow()} on. */
    public int lines() {
        return lines;
    }

    /** The column of the first point of a weighed row. */
    public long lineColumn(int line) {
        return lineColumns[line];
    }

    /** The index past the last point of a weighed row. */
    public int lineEnd(int line) {
        return lineEnds[line];
    }

    /** The place of a point on the grid of a scale. */
    public static double x(long row, long column, double scale) {
        double spacing = SPACING * scale;
        return x((column + shift(row)) * spacing, row * (ROW * spacing));
    }

    public static double z(long row, long column, double scale) {
        double spacing = SPACING * scale;
        return z((column + shift(row)) * spacing, row * (ROW * spacing));
    }

    private static double shift(long row) {
        return (row & 1L) * 0.5D;
    }

    private static double x(double along, double across) {
        return COS * along - SIN * across;
    }

    private static double z(double along, double across) {
        return COS * across + SIN * along;
    }

    /** The place itself, where a grid of this scale has no numbers for its points. */
    private void alone(double x, double z) {
        along[0] = COS * x + SIN * z;
        across[0] = COS * z - SIN * x;
        weights[0] = 1D;
        total = 1D;
        size = 1;
    }

    public int size() {
        return size;
    }

    public double x(int index) {
        return x(along[index], across[index]);
    }

    public double z(int index) {
        return z(along[index], across[index]);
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
