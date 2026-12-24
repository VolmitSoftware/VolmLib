package art.arcane.volmlib.util.noise.program;

import art.arcane.volmlib.util.noise.OffsetNoiseGenerator;
import art.arcane.volmlib.util.noise.PatternBatch;

/** A generator with a batch of its own: blocks go through it, single points through the generator. */
final class PatternKernel extends PrimitiveKernel.GenericKernel {
    private final PatternBatch batch;
    private final double shiftX;
    private final double shiftZ;

    PatternKernel(OffsetNoiseGenerator generator, PatternBatch batch) {
        super(generator);
        this.batch = batch;
        shiftX = generator.getOffsetX();
        shiftZ = generator.getOffsetZ();
    }

    @Override
    void noise2(double[] u, double[] v, double[] out, int count) {
        batch.noise2(u, v, shiftX, shiftZ, out, count);
    }

    @Override
    void signed2(double[] u, double[] v, double[] out, int count) {
        batch.noise2(u, v, shiftX, shiftZ, out, count);
        sign(out, count);
    }

    @Override
    void noise3(double[] u, double[] v, double[] w, double[] out, int count) {
        batch.noise3(u, v, w, shiftX, shiftZ, out, count);
    }

    @Override
    void signed3(double[] u, double[] v, double[] w, double[] out, int count) {
        batch.noise3(u, v, w, shiftX, shiftZ, out, count);
        sign(out, count);
    }

    private static void sign(double[] out, int count) {
        for (int index = 0; index < count; index++) {
            out[index] = (out[index] * 2D) - 1D;
        }
    }
}
