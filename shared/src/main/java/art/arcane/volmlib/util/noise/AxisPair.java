package art.arcane.volmlib.util.noise;

/**
 * The generators that bend two axes of the same point. They differ only in their seed, so simplex and Perlin noise find
 * the lattice cell once and read two gradients per corner. The values are bit for bit those of two single calls.
 */
public abstract class AxisPair {
    /** Two generators on one lattice where possible, otherwise two plain calls. */
    public static AxisPair of(NoiseGenerator first, NoiseGenerator second) {
        LatticeSpec spec = LatticeSpec.of(first);
        LatticeSpec other = LatticeSpec.of(second);
        if (spec == null || other == null || !spec.sharesLattice(other)) {
            return new SeparatePair(first, second);
        }
        return spec.kind() == LatticeSpec.Kind.PERLIN
                ? new PerlinPair(spec, other.seed()) : new SimplexPair(spec, other.seed());
    }

    public abstract boolean sharesLattice();

    abstract void planar(double x, double z, boolean signed, double[] first, double[] second, int index);

    abstract void volume(double x, double y, double z, boolean signed, double[] first, double[] second, int index);

    public final void planar(double[] x, double[] z, boolean signed, double[] first, double[] second, int count) {
        for (int index = 0; index < count; index++) {
            planar(x[index], z[index], signed, first, second, index);
        }
    }

    public final void volume(double[] x, double[] y, double[] z, boolean signed, double[] first, double[] second, int count) {
        for (int index = 0; index < count; index++) {
            volume(x[index], y[index], z[index], signed, first, second, index);
        }
    }

    // Both values are read before either is stored: a custom generator may use the caller's buffers itself.
    private static final class SeparatePair extends AxisPair {
        private final NoiseGenerator firstSource;
        private final NoiseGenerator secondSource;

        private SeparatePair(NoiseGenerator firstSource, NoiseGenerator secondSource) {
            this.firstSource = firstSource;
            this.secondSource = secondSource;
        }

        @Override
        public boolean sharesLattice() {
            return false;
        }

        @Override
        void planar(double x, double z, boolean signed, double[] first, double[] second, int index) {
            double value = signed ? firstSource.noiseSigned(x, z) : firstSource.noise(x, z);
            second[index] = signed ? secondSource.noiseSigned(x, z) : secondSource.noise(x, z);
            first[index] = value;
        }

        @Override
        void volume(double x, double y, double z, boolean signed, double[] first, double[] second, int index) {
            double value = signed ? firstSource.noiseSigned(x, y, z) : firstSource.noise(x, y, z);
            second[index] = signed ? secondSource.noiseSigned(x, y, z) : secondSource.noise(x, y, z);
            first[index] = value;
        }
    }
}
