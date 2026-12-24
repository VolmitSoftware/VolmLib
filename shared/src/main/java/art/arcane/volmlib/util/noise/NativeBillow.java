package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.VolmLog;

import java.lang.invoke.MethodHandle;
import java.util.concurrent.atomic.AtomicLong;

/** The native kernel for two-dimensional billow noise at 8 and 9 octaves, on platforms that have one. */
public final class NativeBillow {
    private static final double MAXIMUM_COORDINATE = 30_000_000D;
    private static final boolean DIAGNOSTICS = Boolean.getBoolean("volmlib.noise.nativeBillowDiagnostics");
    private static final AtomicLong SAMPLES = new AtomicLong();
    private static final Backend BACKEND = createBackend();
    private static final MethodHandle SAMPLE = BACKEND.sample();

    private NativeBillow() {
    }

    static boolean covers(double x, double z, int octaves) {
        return SAMPLE != null && (octaves == 8 || octaves == 9)
                && Math.abs(x) <= MAXIMUM_COORDINATE && Math.abs(z) <= MAXIMUM_COORDINATE;
    }

    static double sample(long seed, double x, double z, int octaves, double bounding) {
        try {
            double result = (double) SAMPLE.invokeExact(seed, x, z, octaves, bounding);
            if (DIAGNOSTICS) {
                SAMPLES.incrementAndGet();
            }
            return result;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Native billow sampling failed", failure);
        }
    }

    public static String status() {
        return BACKEND.status();
    }

    public static long sampleCount() {
        return SAMPLES.get();
    }

    private static Backend createBackend() {
        if (!Boolean.parseBoolean(System.getProperty("volmlib.noise.nativeBillow", "true"))) {
            return new Backend(null, "java-disabled");
        }
        if (Runtime.version().feature() < 25) {
            return new Backend(null, "java-unsupported-runtime");
        }
        try {
            return (Backend) Class.forName("art.arcane.volmlib.util.noise.NativeBillowLoader")
                    .getMethod("load").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            VolmLog.warning("Noise", "Native billow initialization failed; using Java", failure);
            return new Backend(null, "java-initialization-failed");
        }
    }

    record Backend(MethodHandle sample, String status) {
    }
}
