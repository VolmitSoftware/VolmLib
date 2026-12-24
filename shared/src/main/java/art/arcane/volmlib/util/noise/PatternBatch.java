package art.arcane.volmlib.util.noise;

import java.util.Arrays;

/** Fills a run of points with the bits that single calls of the same generator return. */
public abstract class PatternBatch {
    static final int BLOCK = 256;
    private static final ScratchPool<Octaves> OCTAVES = new ScratchPool<>(Octaves::new);

    private final PatternNoise source;

    PatternBatch(PatternNoise source) {
        this.source = source;
    }

    /** Null when single calls are already the cheapest way. */
    public static PatternBatch of(NoiseGenerator generator) {
        if (generator instanceof PlateauNoise plateau) {
            return new PlateauBatch(plateau);
        }
        return generator instanceof ErodedNoise eroded ? new ErodedBatch(eroded) : null;
    }

    public final void noise2(double[] x, double[] z, double shiftX, double shiftZ, double[] out, int count) {
        int octaves = source.getOctaves();
        if (octaves == 1) {
            fill(x, z, 0, count, shiftX, shiftZ, 1D, out, 0);
            return;
        }
        Octaves scratch = OCTAVES.acquire();
        try {
            for (int start = 0; start < count; start += BLOCK) {
                int length = Math.min(BLOCK, count - start);
                scratch.begin(length);
                for (int octave = 0; octave < octaves; octave++) {
                    fill(x, z, start, length, shiftX, shiftZ, scratch.frequency, scratch.values, 0);
                    scratch.add(length);
                }
                scratch.finish(source.getBounding(), out, start, length);
            }
        } finally {
            scratch.release();
        }
    }

    public final void noise3(double[] x, double[] y, double[] z, double shiftX, double shiftZ, double[] out, int count) {
        int octaves = source.getOctaves();
        if (octaves == 1) {
            fill(x, y, z, 0, count, shiftX, shiftZ, 1D, out, 0);
            return;
        }
        Octaves scratch = OCTAVES.acquire();
        try {
            for (int start = 0; start < count; start += BLOCK) {
                int length = Math.min(BLOCK, count - start);
                scratch.begin(length);
                for (int octave = 0; octave < octaves; octave++) {
                    fill(x, y, z, start, length, shiftX, shiftZ, scratch.frequency, scratch.values, 0);
                    scratch.add(length);
                }
                scratch.finish(source.getBounding(), out, start, length);
            }
        } finally {
            scratch.release();
        }
    }

    abstract void fill(double[] x, double[] z, int from, int count, double shiftX, double shiftZ, double frequency, double[] out, int to);

    abstract void fill(double[] x, double[] y, double[] z, int from, int count, double shiftX, double shiftZ, double frequency,
                       double[] out, int to);

    private static final class Octaves extends ScratchLease {
        private final double[] values = new double[BLOCK];
        private final double[] sums = new double[BLOCK];
        private double frequency;
        private double amplitude;

        private void begin(int length) {
            Arrays.fill(sums, 0, length, 0D);
            frequency = 1D;
            amplitude = 1D;
        }

        private void add(int length) {
            for (int index = 0; index < length; index++) {
                sums[index] += values[index] * amplitude;
            }
            frequency *= 2D;
            amplitude *= 0.5D;
        }

        private void finish(double bounding, double[] out, int start, int length) {
            for (int index = 0; index < length; index++) {
                out[start + index] = sums[index] * bounding;
            }
        }
    }
}
