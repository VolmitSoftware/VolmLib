package art.arcane.volmlib.util.noise;

/** Hills whose slopes carry gullies: stripes laid along the line of steepest descent of the hill below them. */
public final class ErodedNoise extends PatternNoise {
    static final int HILL_LEVELS = 2;
    static final int GULLY_LEVELS = 2;
    static final double FREQUENCY = 0.55D;

    final long seed;
    private final FastNoiseDouble volume;

    public ErodedNoise(long seed) {
        this.seed = LandShapes.mix(seed);
        volume = new FastNoiseDouble(this.seed);
        volume.setFrequency(1D);
    }

    @Override
    protected double sample(double x, double z) {
        double height = 0D;
        double slopeX = 0D;
        double slopeZ = 0D;
        double amplitude = 1D;
        double frequency = FREQUENCY;
        for (int level = 0; level < HILL_LEVELS + GULLY_LEVELS; level++) {
            double px = x * frequency;
            double pz = z * frequency;
            double skew = (px + pz) * LandShapes.SKEW;
            double floorX = Math.floor(px + skew);
            double floorZ = Math.floor(pz + skew);
            double unskew = (floorX + floorZ) * LandShapes.UNSKEW;
            double x0 = px - (floorX - unskew);
            double z0 = pz - (floorZ - unskew);
            boolean lower = x0 > z0;
            double x1 = lower ? x0 - 1D + LandShapes.UNSKEW : x0 + LandShapes.UNSKEW;
            double z1 = lower ? z0 + LandShapes.UNSKEW : z0 - 1D + LandShapes.UNSKEW;
            double x2 = x0 - 1D + 2D * LandShapes.UNSKEW;
            double z2 = z0 - 1D + 2D * LandShapes.UNSKEW;
            long levelSeed = seed + level;
            long baseX = (long) floorX * LandShapes.PRIME_X;
            long baseZ = (long) floorZ * LandShapes.PRIME_Z;
            long key0 = levelSeed ^ baseX ^ baseZ;
            long key1 = levelSeed ^ (lower ? (baseX + LandShapes.PRIME_X) ^ baseZ : baseX ^ (baseZ + LandShapes.PRIME_Z));
            long key2 = levelSeed ^ (baseX + LandShapes.PRIME_X) ^ (baseZ + LandShapes.PRIME_Z);
            double t0 = Math.max(0D, 0.5D - x0 * x0 - z0 * z0);
            double t1 = Math.max(0D, 0.5D - x1 * x1 - z1 * z1);
            double t2 = Math.max(0D, 0.5D - x2 * x2 - z2 * z2);
            double cube0 = t0 * t0 * t0;
            double cube1 = t1 * t1 * t1;
            double cube2 = t2 * t2 * t2;
            double steepness = slopeX * slopeX + slopeZ * slopeZ;
            if (level < HILL_LEVELS) {
                int index0 = LandShapes.gradientIndex(key0);
                int index1 = LandShapes.gradientIndex(key1);
                int index2 = LandShapes.gradientIndex(key2);
                double gx0 = LandShapes.gradientX(index0);
                double gz0 = LandShapes.gradientZ(index0);
                double gx1 = LandShapes.gradientX(index1);
                double gz1 = LandShapes.gradientZ(index1);
                double gx2 = LandShapes.gradientX(index2);
                double gz2 = LandShapes.gradientZ(index2);
                double dot0 = gx0 * x0 + gz0 * z0;
                double dot1 = gx1 * x1 + gz1 * z1;
                double dot2 = gx2 * x2 + gz2 * z2;
                double hill = LandShapes.SIMPLEX_AMPLITUDE * (cube0 * t0 * dot0 + cube1 * t1 * dot1 + cube2 * t2 * dot2);
                double deltaX = cube0 * (t0 * gx0 - 8D * x0 * dot0) + cube1 * (t1 * gx1 - 8D * x1 * dot1) + cube2 * (t2 * gx2 - 8D * x2 * dot2);
                double deltaZ = cube0 * (t0 * gz0 - 8D * z0 * dot0) + cube1 * (t1 * gz1 - 8D * z1 * dot1) + cube2 * (t2 * gz2 - 8D * z2 * dot2);
                double strength = amplitude / (1D + 0.35D * steepness);
                double lift = LandShapes.SIMPLEX_AMPLITUDE * frequency * strength;
                if (level == 0) {
                    double crest = Math.sqrt(hill * hill + 0.03D);
                    lift *= -2D * hill / crest;
                    height = 1D - 2D * crest;
                } else {
                    height += hill * strength;
                }
                slopeX += deltaX * lift;
                slopeZ += deltaZ * lift;
            } else {
                double scale = 1.35D / Math.sqrt(steepness + 0.02D);
                double alongX = -slopeZ * scale;
                double alongZ = slopeX * scale;
                double u0 = x0 * alongX + z0 * alongZ + phase(key0);
                double u1 = x1 * alongX + z1 * alongZ + phase(key1);
                double u2 = x2 * alongX + z2 * alongZ + phase(key2);
                u0 -= Math.floor(u0);
                u1 -= Math.floor(u1);
                u2 -= Math.floor(u2);
                double q0 = u0 - u0 * u0;
                double q1 = u1 - u1 * u1;
                double q2 = u2 - u2 * u2;
                double wave0 = cube0 * (1D - 32D * q0 * q0);
                double wave1 = cube1 * (1D - 32D * q1 * q1);
                double wave2 = cube2 * (1D - 32D * q2 * q2);
                double slant = -64D * (cube0 * t0 * q0 * (1D - 2D * u0) + cube1 * t1 * q1 * (1D - 2D * u1) + cube2 * t2 * q2 * (1D - 2D * u2));
                double strength = amplitude * 22D * steepness / (steepness + 1.5D);
                double lift = strength * frequency * 0.7D;
                height += strength * (wave0 * t0 + wave1 * t1 + wave2 * t2);
                slopeX += lift * (slant * alongX - 8D * (wave0 * x0 + wave1 * x1 + wave2 * x2));
                slopeZ += lift * (slant * alongZ - 8D * (wave0 * z0 + wave1 * z1 + wave2 * z2));
            }
            frequency *= growth(level);
            amplitude *= 0.5D;
        }
        return shape(height);
    }

    @Override
    protected double sample(double x, double y, double z) {
        double sum = 0D;
        double damping = 0D;
        double amplitude = 1D;
        double frequency = 0.55D;
        for (int level = 0; level < 4; level++) {
            double shift = level * 17.3D;
            double value = volume.GetSimplex(x * frequency + shift, y * frequency, z * frequency - shift);
            damping += value * value;
            sum += amplitude * value / (1D + 2D * damping);
            amplitude *= 0.5D;
            frequency *= 2.03D;
        }
        return LandShapes.clamp(0.5D + sum * 0.85D);
    }

    static double growth(int level) {
        return level == HILL_LEVELS - 1 ? 1.9D : 2.02D;
    }

    static double shape(double height) {
        return LandShapes.clamp(0.4D + height * 0.5D);
    }

    static double phase(long key) {
        return LandShapes.unit16(LandShapes.mix(key), 40);
    }
}
