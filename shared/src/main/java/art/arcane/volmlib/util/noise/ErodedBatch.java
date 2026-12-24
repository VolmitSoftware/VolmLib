package art.arcane.volmlib.util.noise;

import java.util.Arrays;

/** Works level by level through a block, so the long dependency chain of one sample never stalls the next. */
final class ErodedBatch extends PatternBatch {
    private static final double UNSKEW = LandShapes.UNSKEW;
    private static final ScratchPool<Scratch> SCRATCH = new ScratchPool<>(Scratch::new);

    private final ErodedNoise noise;

    ErodedBatch(ErodedNoise noise) {
        super(noise);
        this.noise = noise;
    }

    @Override
    void fill(double[] x, double[] z, int from, int count, double shiftX, double shiftZ, double frequency, double[] out, int to) {
        Scratch scratch = SCRATCH.acquire();
        try {
            for (int start = 0; start < count; start += BLOCK) {
                int length = Math.min(BLOCK, count - start);
                for (int index = 0; index < length; index++) {
                    scratch.x[index] = (x[from + start + index] + shiftX) * frequency;
                    scratch.z[index] = (z[from + start + index] + shiftZ) * frequency;
                }
                levels(scratch, length);
                double[] height = scratch.height;
                for (int index = 0; index < length; index++) {
                    out[to + start + index] = ErodedNoise.shape(height[index]);
                }
            }
        } finally {
            scratch.release();
        }
    }

    @Override
    void fill(double[] x, double[] y, double[] z, int from, int count, double shiftX, double shiftZ, double frequency, double[] out, int to) {
        for (int index = 0; index < count; index++) {
            out[to + index] = noise.sample((x[from + index] + shiftX) * frequency, y[from + index] * frequency, (z[from + index] + shiftZ) * frequency);
        }
    }

    private void levels(Scratch scratch, int length) {
        Arrays.fill(scratch.height, 0, length, 0D);
        Arrays.fill(scratch.slopeX, 0, length, 0D);
        Arrays.fill(scratch.slopeZ, 0, length, 0D);
        double amplitude = 1D;
        double frequency = ErodedNoise.FREQUENCY;
        for (int level = 0; level < ErodedNoise.HILL_LEVELS + ErodedNoise.GULLY_LEVELS; level++) {
            place(scratch.x, scratch.z, frequency, scratch.cellX, scratch.cellZ, scratch.x0, scratch.z0, length);
            boolean hill = level < ErodedNoise.HILL_LEVELS;
            if (hill) {
                loadGradients(scratch, noise.seed + level, length);
            } else {
                loadPhases(scratch, noise.seed + level, length);
            }
            corners(scratch.x0, scratch.z0, scratch.x1, scratch.z1, scratch.x2, scratch.z2, length);
            if (hill) {
                hills(scratch, amplitude, frequency, length, level == 0);
            } else {
                gullies(scratch, amplitude, frequency, length);
            }
            frequency *= ErodedNoise.growth(level);
            amplitude *= 0.5D;
        }
    }

    private static void place(double[] x, double[] z, double frequency, double[] cellX, double[] cellZ, double[] localX, double[] localZ, int length) {
        for (int index = 0; index < length; index++) {
            double px = x[index] * frequency;
            double pz = z[index] * frequency;
            double skew = (px + pz) * LandShapes.SKEW;
            double floorX = Math.floor(px + skew);
            double floorZ = Math.floor(pz + skew);
            double unskew = (floorX + floorZ) * UNSKEW;
            cellX[index] = floorX;
            cellZ[index] = floorZ;
            localX[index] = px - (floorX - unskew);
            localZ[index] = pz - (floorZ - unskew);
        }
    }

    /** The second corner arrives as its step along x: one or zero. */
    private static void corners(double[] x0, double[] z0, double[] x1, double[] z1, double[] x2, double[] z2, int length) {
        for (int index = 0; index < length; index++) {
            double step = x1[index];
            x1[index] = x0[index] - step + UNSKEW;
            z1[index] = z0[index] - (1D - step) + UNSKEW;
            x2[index] = x0[index] - 1D + 2D * UNSKEW;
            z2[index] = z0[index] - 1D + 2D * UNSKEW;
        }
    }

    private static void loadGradients(Scratch scratch, long seed, int length) {
        double lastX = Double.NaN;
        double lastZ = Double.NaN;
        boolean lastLower = false;
        double stepX = 0D;
        int index0 = 0;
        int index1 = 0;
        int index2 = 0;
        for (int index = 0; index < length; index++) {
            double cellX = scratch.cellX[index];
            double cellZ = scratch.cellZ[index];
            boolean lower = scratch.x0[index] > scratch.z0[index];
            if (cellX != lastX || cellZ != lastZ || lower != lastLower) {
                lastX = cellX;
                lastZ = cellZ;
                lastLower = lower;
                stepX = lower ? 1D : 0D;
                long baseX = (long) cellX * LandShapes.PRIME_X;
                long baseZ = (long) cellZ * LandShapes.PRIME_Z;
                index0 = LandShapes.gradientIndex(seed ^ baseX ^ baseZ);
                index1 = LandShapes.gradientIndex(seed ^ (lower ? (baseX + LandShapes.PRIME_X) ^ baseZ : baseX ^ (baseZ + LandShapes.PRIME_Z)));
                index2 = LandShapes.gradientIndex(seed ^ (baseX + LandShapes.PRIME_X) ^ (baseZ + LandShapes.PRIME_Z));
            }
            scratch.x1[index] = stepX;
            scratch.a0[index] = LandShapes.gradientX(index0);
            scratch.b0[index] = LandShapes.gradientZ(index0);
            scratch.a1[index] = LandShapes.gradientX(index1);
            scratch.b1[index] = LandShapes.gradientZ(index1);
            scratch.a2[index] = LandShapes.gradientX(index2);
            scratch.b2[index] = LandShapes.gradientZ(index2);
        }
    }

    private static void loadPhases(Scratch scratch, long seed, int length) {
        double lastX = Double.NaN;
        double lastZ = Double.NaN;
        boolean lastLower = false;
        double stepX = 0D;
        double phase0 = 0D;
        double phase1 = 0D;
        double phase2 = 0D;
        for (int index = 0; index < length; index++) {
            double cellX = scratch.cellX[index];
            double cellZ = scratch.cellZ[index];
            boolean lower = scratch.x0[index] > scratch.z0[index];
            if (cellX != lastX || cellZ != lastZ || lower != lastLower) {
                lastX = cellX;
                lastZ = cellZ;
                lastLower = lower;
                stepX = lower ? 1D : 0D;
                long baseX = (long) cellX * LandShapes.PRIME_X;
                long baseZ = (long) cellZ * LandShapes.PRIME_Z;
                phase0 = ErodedNoise.phase(seed ^ baseX ^ baseZ);
                phase1 = ErodedNoise.phase(seed ^ (lower ? (baseX + LandShapes.PRIME_X) ^ baseZ : baseX ^ (baseZ + LandShapes.PRIME_Z)));
                phase2 = ErodedNoise.phase(seed ^ (baseX + LandShapes.PRIME_X) ^ (baseZ + LandShapes.PRIME_Z));
            }
            scratch.x1[index] = stepX;
            scratch.a0[index] = phase0;
            scratch.a1[index] = phase1;
            scratch.a2[index] = phase2;
        }
    }

    private static void hills(Scratch scratch, double amplitude, double frequency, int length, boolean crested) {
        double[] hills = scratch.value;
        double[] deltasX = scratch.deltaX;
        double[] deltasZ = scratch.deltaZ;
        firstHill(scratch.x0, scratch.z0, scratch.a0, scratch.b0, hills, deltasX, deltasZ, length);
        addHill(scratch.x1, scratch.z1, scratch.a1, scratch.b1, hills, deltasX, deltasZ, length);
        addHill(scratch.x2, scratch.z2, scratch.a2, scratch.b2, hills, deltasX, deltasZ, length);
        if (crested) {
            crest(hills, deltasX, deltasZ, scratch.height, scratch.slopeX, scratch.slopeZ, amplitude, frequency, length);
        } else {
            raise(hills, deltasX, deltasZ, scratch.height, scratch.slopeX, scratch.slopeZ, amplitude, frequency, length);
        }
    }

    private static void firstHill(double[] cornerX, double[] cornerZ, double[] gradientX, double[] gradientZ,
                                  double[] hills, double[] deltasX, double[] deltasZ, int length) {
        for (int index = 0; index < length; index++) {
            double x = cornerX[index];
            double z = cornerZ[index];
            double gx = gradientX[index];
            double gz = gradientZ[index];
            double t = Math.max(0D, 0.5D - x * x - z * z);
            double cube = t * t * t;
            double dot = gx * x + gz * z;
            hills[index] = cube * t * dot;
            deltasX[index] = cube * (t * gx - 8D * x * dot);
            deltasZ[index] = cube * (t * gz - 8D * z * dot);
        }
    }

    private static void addHill(double[] cornerX, double[] cornerZ, double[] gradientX, double[] gradientZ,
                                double[] hills, double[] deltasX, double[] deltasZ, int length) {
        for (int index = 0; index < length; index++) {
            double x = cornerX[index];
            double z = cornerZ[index];
            double gx = gradientX[index];
            double gz = gradientZ[index];
            double t = Math.max(0D, 0.5D - x * x - z * z);
            double cube = t * t * t;
            double dot = gx * x + gz * z;
            hills[index] += cube * t * dot;
            deltasX[index] += cube * (t * gx - 8D * x * dot);
            deltasZ[index] += cube * (t * gz - 8D * z * dot);
        }
    }

    private static void crest(double[] hills, double[] deltasX, double[] deltasZ, double[] height, double[] slopeX, double[] slopeZ,
                              double amplitude, double frequency, int length) {
        for (int index = 0; index < length; index++) {
            double hill = LandShapes.SIMPLEX_AMPLITUDE * hills[index];
            double crest = Math.sqrt(hill * hill + 0.03D);
            double lift = LandShapes.SIMPLEX_AMPLITUDE * frequency * amplitude * (-2D * hill / crest);
            height[index] = 1D - 2D * crest;
            slopeX[index] = deltasX[index] * lift;
            slopeZ[index] = deltasZ[index] * lift;
        }
    }

    private static void raise(double[] hills, double[] deltasX, double[] deltasZ, double[] height, double[] slopeX, double[] slopeZ,
                              double amplitude, double frequency, int length) {
        for (int index = 0; index < length; index++) {
            double steepness = slopeX[index] * slopeX[index] + slopeZ[index] * slopeZ[index];
            double strength = amplitude / (1D + 0.35D * steepness);
            double lift = LandShapes.SIMPLEX_AMPLITUDE * frequency * strength;
            height[index] += LandShapes.SIMPLEX_AMPLITUDE * hills[index] * strength;
            slopeX[index] += deltasX[index] * lift;
            slopeZ[index] += deltasZ[index] * lift;
        }
    }

    private static void gullies(Scratch scratch, double amplitude, double frequency, int length) {
        double[] alongX = scratch.b0;
        double[] alongZ = scratch.b1;
        double[] strengths = scratch.b2;
        aim(scratch.slopeX, scratch.slopeZ, alongX, alongZ, strengths, amplitude, length);
        firstGully(scratch.x0, scratch.z0, scratch.a0, alongX, alongZ, scratch.value, scratch.slant, scratch.deltaX, scratch.deltaZ, length);
        addGully(scratch.x1, scratch.z1, scratch.a1, alongX, alongZ, scratch.value, scratch.slant, scratch.deltaX, scratch.deltaZ, length);
        addGully(scratch.x2, scratch.z2, scratch.a2, alongX, alongZ, scratch.value, scratch.slant, scratch.deltaX, scratch.deltaZ, length);
        carve(scratch, alongX, alongZ, strengths, frequency, length);
    }

    private static void aim(double[] slopeX, double[] slopeZ, double[] alongX, double[] alongZ, double[] strengths, double amplitude, int length) {
        for (int index = 0; index < length; index++) {
            double steepness = slopeX[index] * slopeX[index] + slopeZ[index] * slopeZ[index];
            double scale = 1.35D / Math.sqrt(steepness + 0.02D);
            alongX[index] = -slopeZ[index] * scale;
            alongZ[index] = slopeX[index] * scale;
            strengths[index] = amplitude * 22D * steepness / (steepness + 1.5D);
        }
    }

    private static void firstGully(double[] cornerX, double[] cornerZ, double[] phase, double[] alongX, double[] alongZ,
                                   double[] values, double[] slants, double[] deltasX, double[] deltasZ, int length) {
        for (int index = 0; index < length; index++) {
            double x = cornerX[index];
            double z = cornerZ[index];
            double t = Math.max(0D, 0.5D - x * x - z * z);
            double cube = t * t * t;
            double turn = x * alongX[index] + z * alongZ[index] + phase[index];
            turn -= Math.floor(turn);
            double bend = turn - turn * turn;
            double wave = cube * (1D - 32D * bend * bend);
            values[index] = wave * t;
            slants[index] = cube * t * bend * (1D - 2D * turn);
            deltasX[index] = wave * x;
            deltasZ[index] = wave * z;
        }
    }

    private static void addGully(double[] cornerX, double[] cornerZ, double[] phase, double[] alongX, double[] alongZ,
                                 double[] values, double[] slants, double[] deltasX, double[] deltasZ, int length) {
        for (int index = 0; index < length; index++) {
            double x = cornerX[index];
            double z = cornerZ[index];
            double t = Math.max(0D, 0.5D - x * x - z * z);
            double cube = t * t * t;
            double turn = x * alongX[index] + z * alongZ[index] + phase[index];
            turn -= Math.floor(turn);
            double bend = turn - turn * turn;
            double wave = cube * (1D - 32D * bend * bend);
            values[index] += wave * t;
            slants[index] += cube * t * bend * (1D - 2D * turn);
            deltasX[index] += wave * x;
            deltasZ[index] += wave * z;
        }
    }

    private static void carve(Scratch scratch, double[] alongX, double[] alongZ, double[] strengths, double frequency, int length) {
        double[] height = scratch.height;
        double[] slopeX = scratch.slopeX;
        double[] slopeZ = scratch.slopeZ;
        double[] values = scratch.value;
        double[] slants = scratch.slant;
        double[] deltasX = scratch.deltaX;
        double[] deltasZ = scratch.deltaZ;
        for (int index = 0; index < length; index++) {
            double strength = strengths[index];
            double lift = strength * frequency * 0.7D;
            double slant = -64D * slants[index];
            height[index] += strength * values[index];
            slopeX[index] += lift * (slant * alongX[index] - 8D * deltasX[index]);
            slopeZ[index] += lift * (slant * alongZ[index] - 8D * deltasZ[index]);
        }
    }

    private static final class Scratch extends ScratchLease {
        private final double[] x = new double[BLOCK];
        private final double[] z = new double[BLOCK];
        private final double[] cellX = new double[BLOCK];
        private final double[] cellZ = new double[BLOCK];
        private final double[] x0 = new double[BLOCK];
        private final double[] z0 = new double[BLOCK];
        private final double[] x1 = new double[BLOCK];
        private final double[] z1 = new double[BLOCK];
        private final double[] a0 = new double[BLOCK];
        private final double[] b0 = new double[BLOCK];
        private final double[] a1 = new double[BLOCK];
        private final double[] b1 = new double[BLOCK];
        private final double[] a2 = new double[BLOCK];
        private final double[] b2 = new double[BLOCK];
        private final double[] x2 = new double[BLOCK];
        private final double[] z2 = new double[BLOCK];
        private final double[] value = new double[BLOCK];
        private final double[] slant = new double[BLOCK];
        private final double[] deltaX = new double[BLOCK];
        private final double[] deltaZ = new double[BLOCK];
        private final double[] height = new double[BLOCK];
        private final double[] slopeX = new double[BLOCK];
        private final double[] slopeZ = new double[BLOCK];
    }
}
