package art.arcane.volmlib.util.noise;

/** What a gradient noise needs besides its seed. Two noises with equal settings can share their lattice work. */
record LatticeSpec(Kind kind, long seed, double shiftX, double shiftZ, double frequency, int octaves, double lacunarity, double gain,
                   double bounding, FastNoiseDouble.Longerp easing) {
    static LatticeSpec of(NoiseGenerator generator) {
        if (generator == null || generator.getClass() != OffsetNoiseGenerator.class) {
            return null;
        }
        OffsetNoiseGenerator offset = (OffsetNoiseGenerator) generator;
        NoiseGenerator base = offset.getBase();
        Class<?> type = base.getClass();
        if (type == SimplexNoise.class) {
            SimplexNoise simplex = (SimplexNoise) base;
            return ladder(Kind.SIMPLEX, simplex.getFastNoise(), offset, simplex.getOctaves(), simplex.getOctaveBounding());
        }
        if (type == PerlinNoise.class) {
            PerlinNoise perlin = (PerlinNoise) base;
            return ladder(Kind.PERLIN, perlin.getFastNoise(), offset, perlin.getOctaves(), perlin.getOctaveBounding());
        }
        if (type == FractalFBMSimplexNoise.class) {
            return fractal(Kind.SIMPLEX_FBM, ((FractalFBMSimplexNoise) base).getFastNoise(), offset);
        }
        if (type == FractalBillowSimplexNoise.class) {
            return fractal(Kind.SIMPLEX_BILLOW, ((FractalBillowSimplexNoise) base).getFastNoise(), offset);
        }
        return null;
    }

    private static LatticeSpec ladder(Kind kind, FastNoiseDouble noise, OffsetNoiseGenerator offset, int octaves, double bounding) {
        return noise.getClass() != FastNoiseDouble.class ? null
                : new LatticeSpec(kind, noise.getSeed(), offset.getOffsetX(), offset.getOffsetZ(), noise.getFrequency(), octaves,
                2D, 0.5D, bounding, noise.getLongerp());
    }

    private static LatticeSpec fractal(Kind kind, FastNoiseDouble noise, OffsetNoiseGenerator offset) {
        return noise.getClass() != FastNoiseDouble.class ? null
                : new LatticeSpec(kind, noise.getSeed(), offset.getOffsetX(), offset.getOffsetZ(), noise.getFrequency(),
                (int) Math.max(1L, noise.getFractalOctaves()), noise.getFractalLacunarity(), noise.getFractalGain(),
                noise.getFractalBounding(), noise.getLongerp());
    }

    boolean sharesLattice(LatticeSpec other) {
        return kind == other.kind && shiftX == other.shiftX && shiftZ == other.shiftZ && frequency == other.frequency
                && octaves == other.octaves && lacunarity == other.lacunarity && gain == other.gain && bounding == other.bounding
                && easing == other.easing;
    }

    /**
     * The same noise with other gradients in the same cells. The hash gives related gradients to seeds that are both odd
     * or both even, so the new seed is always the other kind.
     */
    NoiseGenerator reseeded(long newSeed) {
        FastNoiseDouble noise = new FastNoiseDouble((newSeed & ~1L) | (~seed & 1L));
        noise.setFrequency(frequency);
        return switch (kind) {
            case SIMPLEX -> new SimplexNoise(noise);
            case SIMPLEX_FBM -> new FractalFBMSimplexNoise(noise);
            case SIMPLEX_BILLOW -> new FractalBillowSimplexNoise(noise);
            case PERLIN -> {
                PerlinNoise perlin = new PerlinNoise(noise);
                noise.setLongerp(easing);
                yield perlin;
            }
        };
    }

    /** Every octave of a fractal has its own seed; a ladder repeats one seed. */
    long seedStep() {
        return kind == Kind.SIMPLEX_FBM || kind == Kind.SIMPLEX_BILLOW ? 1L : 0L;
    }

    enum Kind {
        SIMPLEX,
        SIMPLEX_FBM,
        SIMPLEX_BILLOW,
        PERLIN
    }
}
