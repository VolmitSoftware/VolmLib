package art.arcane.volmlib.util.noise;

final class SimplexPair extends AxisPair {
    private final long firstSeed;
    private final long secondSeed;
    private final long seedStep;
    private final double shiftX;
    private final double shiftZ;
    private final double frequency;
    private final double lacunarity;
    private final double gain;
    private final double bounding;
    private final int octaves;
    private final boolean billow;

    SimplexPair(LatticeSpec spec, long secondSeed) {
        firstSeed = spec.seed();
        this.secondSeed = secondSeed;
        seedStep = spec.seedStep();
        shiftX = spec.shiftX();
        shiftZ = spec.shiftZ();
        frequency = spec.frequency();
        lacunarity = spec.lacunarity();
        gain = spec.gain();
        bounding = spec.bounding();
        octaves = spec.octaves();
        billow = spec.kind() == LatticeSpec.Kind.SIMPLEX_BILLOW;
    }

    @Override
    public boolean sharesLattice() {
        return true;
    }

    @Override
    void planar(double x, double z, boolean signed, double[] first, double[] second, int index) {
        double px = (x + shiftX) * frequency;
        double pz = (z + shiftZ) * frequency;
        lattice(firstSeed, secondSeed, px, pz, first, second, index);
        if (octaves > 1 || billow) {
            double sumA = octave(first[index]);
            double sumB = octave(second[index]);
            double amplitude = 1D;
            for (int octave = 1; octave < octaves; octave++) {
                px *= lacunarity;
                pz *= lacunarity;
                amplitude *= gain;
                lattice(firstSeed + octave * seedStep, secondSeed + octave * seedStep, px, pz, first, second, index);
                sumA += octave(first[index]) * amplitude;
                sumB += octave(second[index]) * amplitude;
            }
            first[index] = sumA * bounding;
            second[index] = sumB * bounding;
        }
        finish(signed, first, second, index);
    }

    @Override
    void volume(double x, double y, double z, boolean signed, double[] first, double[] second, int index) {
        double px = (x + shiftX) * frequency;
        double py = y * frequency;
        double pz = (z + shiftZ) * frequency;
        lattice(firstSeed, secondSeed, px, py, pz, first, second, index);
        if (octaves > 1 || billow) {
            double sumA = octave(first[index]);
            double sumB = octave(second[index]);
            double amplitude = 1D;
            for (int octave = 1; octave < octaves; octave++) {
                px *= lacunarity;
                py *= lacunarity;
                pz *= lacunarity;
                amplitude *= gain;
                lattice(firstSeed + octave * seedStep, secondSeed + octave * seedStep, px, py, pz, first, second, index);
                sumA += octave(first[index]) * amplitude;
                sumB += octave(second[index]) * amplitude;
            }
            first[index] = sumA * bounding;
            second[index] = sumB * bounding;
        }
        finish(signed, first, second, index);
    }

    private double octave(double value) {
        return billow ? Math.abs(value) * 2 - 1 : value;
    }

    /** A billow has no signed form of its own: its signed value is the unsigned one stretched, rounding included. */
    private void finish(boolean signed, double[] first, double[] second, int index) {
        if (signed && !billow) {
            return;
        }
        double a = (first[index] / 2D) + 0.5D;
        double b = (second[index] / 2D) + 0.5D;
        first[index] = signed ? (a * 2D) - 1D : a;
        second[index] = signed ? (b * 2D) - 1D : b;
    }

    private static void lattice(long seedA, long seedB, double x, double y, double[] first, double[] second, int index) {
        double t = (x + y) * FastNoiseDouble.F2;
        long i = FastNoiseDouble.fastFloor(x + t);
        long j = FastNoiseDouble.fastFloor(y + t);
        t = (i + j) * FastNoiseDouble.G2;
        double x0 = x - (i - t);
        double y0 = y - (j - t);
        long alongX = Double.doubleToRawLongBits(y0 - x0) >> 63;
        double x1 = x0 - FastNoiseDouble.oneIf(alongX) + FastNoiseDouble.G2;
        double y1 = y0 - FastNoiseDouble.oneIf(~alongX) + FastNoiseDouble.G2;
        double x2 = x0 - 1 + (2 * FastNoiseDouble.G2);
        double y2 = y0 - 1 + (2 * FastNoiseDouble.G2);
        long hashX = FastNoiseDouble.X_PRIME * i;
        long hashY = FastNoiseDouble.Y_PRIME * j;
        long corner0 = hashX ^ hashY;
        long corner1 = (hashX + (FastNoiseDouble.X_PRIME & alongX)) ^ (hashY + (FastNoiseDouble.Y_PRIME & ~alongX));
        long corner2 = (hashX + FastNoiseDouble.X_PRIME) ^ (hashY + FastNoiseDouble.Y_PRIME);
        double t0 = FastNoiseDouble.simplexFalloff(x0, y0);
        double t1 = FastNoiseDouble.simplexFalloff(x1, y1);
        double t2 = FastNoiseDouble.simplexFalloff(x2, y2);
        first[index] = 50 * (t0 * FastNoiseDouble.gradient2D(seedA ^ corner0, x0, y0)
                + t1 * FastNoiseDouble.gradient2D(seedA ^ corner1, x1, y1)
                + t2 * FastNoiseDouble.gradient2D(seedA ^ corner2, x2, y2) + 0D);
        second[index] = 50 * (t0 * FastNoiseDouble.gradient2D(seedB ^ corner0, x0, y0)
                + t1 * FastNoiseDouble.gradient2D(seedB ^ corner1, x1, y1)
                + t2 * FastNoiseDouble.gradient2D(seedB ^ corner2, x2, y2) + 0D);
    }

    private static void lattice(long seedA, long seedB, double x, double y, double z, double[] first, double[] second, int index) {
        double t = (x + y + z) * FastNoiseDouble.F3;
        long i = FastNoiseDouble.fastFloor(x + t);
        long j = FastNoiseDouble.fastFloor(y + t);
        long k = FastNoiseDouble.fastFloor(z + t);
        t = (i + j + k) * FastNoiseDouble.G3;
        double x0 = x - (i - t);
        double y0 = y - (j - t);
        double z0 = z - (k - t);
        long xBelowY = Double.doubleToRawLongBits(x0 - y0 + 0D) >> 63;
        long yBelowZ = Double.doubleToRawLongBits(y0 - z0 + 0D) >> 63;
        long xBelowZ = Double.doubleToRawLongBits(x0 - z0 + 0D) >> 63;
        long i1 = ~(xBelowY | xBelowZ);
        long j1 = xBelowY & ~yBelowZ;
        long k1 = ~(i1 | j1);
        long i2 = ~(xBelowY & xBelowZ);
        long j2 = xBelowY | ~yBelowZ;
        long k2 = ~(i2 & j2);
        double x1 = x0 - FastNoiseDouble.oneIf(i1) + FastNoiseDouble.G3;
        double y1 = y0 - FastNoiseDouble.oneIf(j1) + FastNoiseDouble.G3;
        double z1 = z0 - FastNoiseDouble.oneIf(k1) + FastNoiseDouble.G3;
        double x2 = x0 - FastNoiseDouble.oneIf(i2) + FastNoiseDouble.F3;
        double y2 = y0 - FastNoiseDouble.oneIf(j2) + FastNoiseDouble.F3;
        double z2 = z0 - FastNoiseDouble.oneIf(k2) + FastNoiseDouble.F3;
        double x3 = x0 + FastNoiseDouble.G33;
        double y3 = y0 + FastNoiseDouble.G33;
        double z3 = z0 + FastNoiseDouble.G33;
        long hashX = FastNoiseDouble.X_PRIME * i;
        long hashY = FastNoiseDouble.Y_PRIME * j;
        long hashZ = FastNoiseDouble.Z_PRIME * k;
        long corner0 = hashX ^ hashY ^ hashZ;
        long corner1 = (hashX + (FastNoiseDouble.X_PRIME & i1)) ^ (hashY + (FastNoiseDouble.Y_PRIME & j1))
                ^ (hashZ + (FastNoiseDouble.Z_PRIME & k1));
        long corner2 = (hashX + (FastNoiseDouble.X_PRIME & i2)) ^ (hashY + (FastNoiseDouble.Y_PRIME & j2))
                ^ (hashZ + (FastNoiseDouble.Z_PRIME & k2));
        long corner3 = (hashX + FastNoiseDouble.X_PRIME) ^ (hashY + FastNoiseDouble.Y_PRIME) ^ (hashZ + FastNoiseDouble.Z_PRIME);
        double t0 = FastNoiseDouble.simplexFalloff(x0, y0, z0);
        double t1 = FastNoiseDouble.simplexFalloff(x1, y1, z1);
        double t2 = FastNoiseDouble.simplexFalloff(x2, y2, z2);
        double t3 = FastNoiseDouble.simplexFalloff(x3, y3, z3);
        first[index] = 32 * (t0 * FastNoiseDouble.gradient3D(seedA ^ corner0, x0, y0, z0)
                + t1 * FastNoiseDouble.gradient3D(seedA ^ corner1, x1, y1, z1)
                + t2 * FastNoiseDouble.gradient3D(seedA ^ corner2, x2, y2, z2)
                + t3 * FastNoiseDouble.gradient3D(seedA ^ corner3, x3, y3, z3) + 0D);
        second[index] = 32 * (t0 * FastNoiseDouble.gradient3D(seedB ^ corner0, x0, y0, z0)
                + t1 * FastNoiseDouble.gradient3D(seedB ^ corner1, x1, y1, z1)
                + t2 * FastNoiseDouble.gradient3D(seedB ^ corner2, x2, y2, z2)
                + t3 * FastNoiseDouble.gradient3D(seedB ^ corner3, x3, y3, z3) + 0D);
    }
}
