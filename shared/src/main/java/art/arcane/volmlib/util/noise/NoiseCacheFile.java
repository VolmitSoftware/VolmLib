package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.VolmLog;
import art.arcane.volmlib.util.cache.FloatCache;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Keeps the baked square of a {@link CNG} in a folder, so it is only computed once per key. */
public final class NoiseCacheFile {
    private NoiseCacheFile() {
    }

    public static CNG cached(CNG noise, int size, String key, File cacheFolder, boolean quiet) {
        if (size <= 0) {
            return noise;
        }

        File file = new File(new File(cacheFolder, ".cache"), key + ".cnm");
        if (file.exists()) {
            try {
                noise.setCache(new FloatCache(file));
                return noise;
            } catch (IOException ignored) {
                // Computed again below, which replaces the unreadable file.
            }
        }

        noise.cached(size);
        write(noise.getCache(), file);
        if (!quiet) {
            VolmLog.info("Noise", "Saved Noise Cache " + file.getName());
        }
        return noise;
    }

    /**
     * A throw mid-write must never leave a truncated .cnm that the read path picks up by existence alone, and two
     * engines caching the same key must not share a temporary file.
     */
    private static void write(FloatCache cache, File file) {
        File temporary = new File(file.getParentFile(), file.getName() + "." + Long.toUnsignedString(System.nanoTime(), 36)
                + "-" + Long.toUnsignedString(Thread.currentThread().getId(), 36) + ".tmp");
        try {
            file.getParentFile().mkdirs();
            try (DataOutputStream output = new DataOutputStream(new FileOutputStream(temporary))) {
                cache.writeCache(output);
            }
            Files.move(temporary.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            try {
                Files.deleteIfExists(temporary.toPath());
            } catch (IOException ignored) {
            }
            throw new RuntimeException(failure);
        }
    }
}
