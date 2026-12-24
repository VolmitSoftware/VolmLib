package art.arcane.volmlib.util.noise;

final class PerlinPair extends AxisPair {
    private final long firstSeed;
    private final long secondSeed;
    private final double shiftX;
    private final double shiftZ;
    private final double frequency;
    private final double bounding;
    private final int octaves;
    private final FastNoiseDouble.Longerp easing;

    PerlinPair(LatticeSpec spec, long secondSeed) {
        firstSeed = spec.seed();
        this.secondSeed = secondSeed;
        shiftX = spec.shiftX();
        shiftZ = spec.shiftZ();
        frequency = spec.frequency();
        bounding = spec.bounding();
        octaves = spec.octaves();
        easing = spec.easing();
    }

    @Override
    public boolean sharesLattice() {
        return true;
    }

    @Override
    void planar(double x, double z, boolean signed, double[] first, double[] second, int index) {
        double px = (x + shiftX) * frequency;
        double pz = (z + shiftZ) * frequency;
        lattice(px, pz, first, second, index);
        if (octaves > 1) {
            double sumA = 0D + first[index];
            double sumB = 0D + second[index];
            double amplitude = 1D;
            for (int octave = 1; octave < octaves; octave++) {
                px *= 2D;
                pz *= 2D;
                amplitude *= 0.5D;
                lattice(px, pz, first, second, index);
                sumA += first[index] * amplitude;
                sumB += second[index] * amplitude;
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
        lattice(px, py, pz, first, second, index);
        if (octaves > 1) {
            double sumA = 0D + first[index];
            double sumB = 0D + second[index];
            double amplitude = 1D;
            for (int octave = 1; octave < octaves; octave++) {
                px *= 2D;
                py *= 2D;
                pz *= 2D;
                amplitude *= 0.5D;
                lattice(px, py, pz, first, second, index);
                sumA += first[index] * amplitude;
                sumB += second[index] * amplitude;
            }
            first[index] = sumA * bounding;
            second[index] = sumB * bounding;
        }
        finish(signed, first, second, index);
    }

    private static void finish(boolean signed, double[] first, double[] second, int index) {
        if (!signed) {
            first[index] = (first[index] / 2D) + 0.5D;
            second[index] = (second[index] / 2D) + 0.5D;
        }
    }

    private double ease(double t) {
        return switch (easing) {
            case Linear -> t;
            case Hermite -> FastNoiseDouble.longerpHermiteFunc(t);
            case Qulongic -> FastNoiseDouble.longerpQulongicFunc(t);
        };
    }

    private void lattice(double x, double y, double[] first, double[] second, int index) {
        long cellX = FastNoiseDouble.fastFloor(x);
        long cellY = FastNoiseDouble.fastFloor(y);
        double x0 = x - cellX;
        double y0 = y - cellY;
        double x1 = x0 - 1;
        double y1 = y0 - 1;
        double easeX = ease(x0);
        double easeY = ease(y0);
        long lowX = FastNoiseDouble.X_PRIME * cellX;
        long lowY = FastNoiseDouble.Y_PRIME * cellY;
        long highX = lowX + FastNoiseDouble.X_PRIME;
        long highY = lowY + FastNoiseDouble.Y_PRIME;
        first[index] = blend(firstSeed, lowX, lowY, highX, highY, x0, y0, x1, y1, easeX, easeY);
        second[index] = blend(secondSeed, lowX, lowY, highX, highY, x0, y0, x1, y1, easeX, easeY);
    }

    private static double blend(long seed, long lowX, long lowY, long highX, long highY, double x0, double y0, double x1, double y1,
                                double easeX, double easeY) {
        double near = FastNoiseDouble.lerp(FastNoiseDouble.gradient2D(seed ^ lowX ^ lowY, x0, y0),
                FastNoiseDouble.gradient2D(seed ^ highX ^ lowY, x1, y0), easeX);
        double far = FastNoiseDouble.lerp(FastNoiseDouble.gradient2D(seed ^ lowX ^ highY, x0, y1),
                FastNoiseDouble.gradient2D(seed ^ highX ^ highY, x1, y1), easeX);
        return FastNoiseDouble.lerp(near, far, easeY);
    }

    private void lattice(double x, double y, double z, double[] first, double[] second, int index) {
        long cellX = FastNoiseDouble.fastFloor(x);
        long cellY = FastNoiseDouble.fastFloor(y);
        long cellZ = FastNoiseDouble.fastFloor(z);
        double x0 = x - cellX;
        double y0 = y - cellY;
        double z0 = z - cellZ;
        double easeX = ease(x0);
        double easeY = ease(y0);
        double easeZ = ease(z0);
        long lowX = FastNoiseDouble.X_PRIME * cellX;
        long lowY = FastNoiseDouble.Y_PRIME * cellY;
        long lowZ = FastNoiseDouble.Z_PRIME * cellZ;
        long highZ = lowZ + FastNoiseDouble.Z_PRIME;
        first[index] = FastNoiseDouble.lerp(slice(firstSeed ^ lowZ, lowX, lowY, x0, y0, z0, easeX, easeY),
                slice(firstSeed ^ highZ, lowX, lowY, x0, y0, z0 - 1, easeX, easeY), easeZ);
        second[index] = FastNoiseDouble.lerp(slice(secondSeed ^ lowZ, lowX, lowY, x0, y0, z0, easeX, easeY),
                slice(secondSeed ^ highZ, lowX, lowY, x0, y0, z0 - 1, easeX, easeY), easeZ);
    }

    private static double slice(long seed, long lowX, long lowY, double x0, double y0, double z, double easeX, double easeY) {
        long highX = lowX + FastNoiseDouble.X_PRIME;
        long highY = lowY + FastNoiseDouble.Y_PRIME;
        double x1 = x0 - 1;
        double y1 = y0 - 1;
        double near = FastNoiseDouble.lerp(FastNoiseDouble.gradient3D(seed ^ lowX ^ lowY, x0, y0, z),
                FastNoiseDouble.gradient3D(seed ^ highX ^ lowY, x1, y0, z), easeX);
        double far = FastNoiseDouble.lerp(FastNoiseDouble.gradient3D(seed ^ lowX ^ highY, x0, y1, z),
                FastNoiseDouble.gradient3D(seed ^ highX ^ highY, x1, y1, z), easeX);
        return FastNoiseDouble.lerp(near, far, easeY);
    }
}
