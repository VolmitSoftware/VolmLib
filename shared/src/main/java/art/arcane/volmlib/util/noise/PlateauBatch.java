package art.arcane.volmlib.util.noise;

import java.util.Arrays;

/** Warps a block of points first, then lays every run that stays in one cell against the points around that cell. */
final class PlateauBatch extends PatternBatch {
    private static final int SHORT_RUN = 6;
    private static final ScratchPool<Scratch> SCRATCH = new ScratchPool<>(Scratch::new);

    private final PlateauNoise noise;

    PlateauBatch(PlateauNoise noise) {
        super(noise);
        this.noise = noise;
    }

    @Override
    void fill(double[] x, double[] z, int from, int count, double shiftX, double shiftZ, double frequency, double[] out, int to) {
        Scratch scratch = SCRATCH.acquire();
        try {
            for (int start = 0; start < count; start += BLOCK) {
                int length = Math.min(BLOCK, count - start);
                warp(scratch, x, z, from + start, length, shiftX, shiftZ, frequency);
                shelves(scratch, length, 0, out, to + start);
            }
        } finally {
            scratch.release();
        }
    }

    @Override
    void fill(double[] x, double[] y, double[] z, int from, int count, double shiftX, double shiftZ, double frequency, double[] out, int to) {
        Scratch scratch = SCRATCH.acquire();
        try {
            for (int start = 0; start < count; start += BLOCK) {
                int length = Math.min(BLOCK, count - start);
                warp(scratch, x, y, z, from + start, length, shiftX, shiftZ, frequency);
                shelves(scratch, length, 1, out, to + start);
            }
        } finally {
            scratch.release();
        }
    }

    private void warp(Scratch scratch, double[] x, double[] z, int from, int length, double shiftX, double shiftZ, double frequency) {
        for (int index = 0; index < length; index++) {
            double px = (x[from + index] + shiftX) * frequency;
            double pz = (z[from + index] + shiftZ) * frequency;
            long warp = LandShapes.simplexPair(noise.warpX, noise.warpZ, px * PlateauNoise.WARP_FREQUENCY, pz * PlateauNoise.WARP_FREQUENCY);
            double bendX = LandShapes.first(warp);
            scratch.x[index] = (px * 0.8D - pz * 0.6D) * PlateauNoise.CELLS + bendX * PlateauNoise.WARP;
            scratch.z[index] = (px * 0.6D + pz * 0.8D) * PlateauNoise.CELLS + LandShapes.second(warp) * PlateauNoise.WARP;
            scratch.steepness[index] = PlateauNoise.steepness(bendX);
        }
    }

    private void warp(Scratch scratch, double[] x, double[] y, double[] z, int from, int length, double shiftX, double shiftZ, double frequency) {
        for (int index = 0; index < length; index++) {
            double px = (x[from + index] + shiftX) * frequency;
            double py = y[from + index] * frequency;
            double pz = (z[from + index] + shiftZ) * frequency;
            long warp = LandShapes.simplexPair(noise.warpX, noise.warpZ, (px + py * 0.6D) * PlateauNoise.WARP_FREQUENCY,
                    (pz - py * 0.8D) * PlateauNoise.WARP_FREQUENCY);
            double bendX = LandShapes.first(warp);
            scratch.x[index] = px * PlateauNoise.CELLS + bendX * PlateauNoise.WARP;
            scratch.y[index] = py * PlateauNoise.CELLS;
            scratch.z[index] = pz * PlateauNoise.CELLS + LandShapes.second(warp) * PlateauNoise.WARP;
            scratch.steepness[index] = PlateauNoise.steepness(bendX);
        }
    }

    private void shelves(Scratch scratch, int length, int layers, double[] out, int to) {
        int from = 0;
        while (from < length) {
            double cellX = Math.floor(scratch.x[from]);
            double cellY = layers == 0 ? 0D : Math.floor(scratch.y[from]);
            double cellZ = Math.floor(scratch.z[from]);
            int end = from + 1;
            while (end < length && Math.floor(scratch.x[end]) == cellX && Math.floor(scratch.z[end]) == cellZ
                    && (layers == 0 || Math.floor(scratch.y[end]) == cellY)) {
                end++;
            }
            if (end - from < SHORT_RUN) {
                for (int index = from; index < end; index++) {
                    out[to + index] = noise.shelves(scratch.x[index], layers == 0 ? 0D : scratch.y[index], scratch.z[index],
                            scratch.steepness[index], layers);
                }
            } else {
                run(scratch, (long) cellX, (long) cellY, (long) cellZ, layers, from, end);
                for (int index = from; index < end; index++) {
                    out[to + index] = scratch.sum[index] / scratch.weights[index];
                }
            }
            from = end;
        }
    }

    private void run(Scratch scratch, long cellX, long cellY, long cellZ, int layers, int from, int end) {
        int points = 0;
        for (long pointY = cellY - layers; pointY <= cellY + layers; pointY++) {
            for (long pointZ = cellZ - 1L; pointZ <= cellZ + 1L; pointZ++) {
                for (long pointX = cellX - 1L; pointX <= cellX + 1L; pointX++) {
                    scratch.hashes[points++] = LandShapes.hash(noise.seed, pointX, pointY, pointZ);
                }
            }
        }
        Arrays.fill(scratch.nearest, from, end, Double.MAX_VALUE);
        Arrays.fill(scratch.sum, from, end, 0D);
        Arrays.fill(scratch.weights, from, end, 0D);
        for (int point = 0; point < points; point++) {
            long hash = scratch.hashes[point];
            double centreX = PlateauNoise.centreX(hash, cellX - 1L + point % 3);
            double centreZ = PlateauNoise.centreZ(hash, cellZ - 1L + point / 3 % 3);
            if (layers == 0) {
                measure(scratch.x, scratch.z, centreX, centreZ, scratch.distance[point], scratch.nearest, from, end);
            } else {
                double centreY = PlateauNoise.centreY(hash, cellY - 1L + point / 9);
                measure(scratch.x, scratch.y, scratch.z, centreX, centreY, centreZ, scratch.distance[point], scratch.nearest, from, end);
            }
        }
        for (int point = 0; point < points; point++) {
            weigh(scratch.distance[point], scratch.nearest, scratch.steepness, PlateauNoise.height(scratch.hashes[point]),
                    scratch.sum, scratch.weights, from, end);
        }
    }

    private static void measure(double[] x, double[] z, double centreX, double centreZ, double[] distance, double[] nearest, int from, int end) {
        for (int index = from; index < end; index++) {
            double deltaX = x[index] - centreX;
            double deltaZ = z[index] - centreZ;
            double square = deltaX * deltaX + deltaZ * deltaZ;
            distance[index] = square;
            nearest[index] = Math.min(nearest[index], square);
        }
    }

    private static void measure(double[] x, double[] y, double[] z, double centreX, double centreY, double centreZ,
                                double[] distance, double[] nearest, int from, int end) {
        for (int index = from; index < end; index++) {
            double deltaX = x[index] - centreX;
            double deltaY = y[index] - centreY;
            double deltaZ = z[index] - centreZ;
            double square = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
            distance[index] = square;
            nearest[index] = Math.min(nearest[index], square);
        }
    }

    private static void weigh(double[] distance, double[] nearest, double[] steepness, double height, double[] sum, double[] weights,
                              int from, int end) {
        for (int index = from; index < end; index++) {
            double weight = Math.max(0D, 1D - (distance[index] - nearest[index]) * steepness[index]);
            weight *= weight;
            sum[index] += weight * height;
            weights[index] += weight;
        }
    }

    private static final class Scratch extends ScratchLease {
        private final double[] x = new double[BLOCK];
        private final double[] y = new double[BLOCK];
        private final double[] z = new double[BLOCK];
        private final double[] steepness = new double[BLOCK];
        private final double[] nearest = new double[BLOCK];
        private final double[] sum = new double[BLOCK];
        private final double[] weights = new double[BLOCK];
        private final double[][] distance = new double[27][BLOCK];
        private final long[] hashes = new long[27];
    }
}
