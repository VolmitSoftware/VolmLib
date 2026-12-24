package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

public class NoiseCacheFileTest {
    private static final int SIZE = 8;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void bakesTheSameSquareAsTheCacheInMemory() {
        CNG stored = NoiseCacheFile.cached(noise(1L), SIZE, "square", folder.getRoot(), true);
        assertArrayEquals(samples(noise(1L).cached(SIZE)), samples(stored), 0D);
    }

    @Test
    public void readsAStoredSquareInsteadOfTheNoise() {
        double[] first = samples(NoiseCacheFile.cached(noise(1L), SIZE, "shared", folder.getRoot(), true));
        CNG other = noise(2L);
        assertNotEquals(first[3], other.noise(3D, 0D), 0D);
        assertArrayEquals(first, samples(NoiseCacheFile.cached(other, SIZE, "shared", folder.getRoot(), true)), 0D);
    }

    @Test
    public void replacesAnUnreadableFile() throws IOException {
        File file = new File(folder.newFolder(".cache"), "broken.cnm");
        Files.write(file.toPath(), new byte[]{0, 0, 0, SIZE, 0, 0, 0, SIZE, 1});
        double[] expected = samples(noise(1L).cached(SIZE));
        assertArrayEquals(expected, samples(NoiseCacheFile.cached(noise(1L), SIZE, "broken", folder.getRoot(), true)), 0D);
        assertEquals(2L * Integer.BYTES + (long) SIZE * SIZE * Float.BYTES, file.length());
        assertArrayEquals(new String[]{"broken.cnm"}, file.getParentFile().list());
    }

    @Test
    public void writesNothingWithoutASize() {
        CNG noise = noise(1L);
        assertSame(noise, NoiseCacheFile.cached(noise, 0, "none", folder.getRoot(), true));
        assertFalse(new File(folder.getRoot(), ".cache").exists());
    }

    @Test
    public void reportsAFolderThatCannotBeWritten() throws IOException {
        File notAFolder = folder.newFile("file");
        assertThrows(RuntimeException.class, () -> NoiseCacheFile.cached(noise(1L), SIZE, "key", notAFolder, true));
    }

    private static CNG noise(long seed) {
        return new CNG(new RNG(seed), new SimplexNoise(seed), 1D, 1);
    }

    private static double[] samples(CNG noise) {
        double[] samples = new double[SIZE * SIZE];
        for (int index = 0; index < samples.length; index++) {
            samples[index] = noise.noise(index % SIZE, index / SIZE);
        }
        return samples;
    }
}
