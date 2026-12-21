package art.arcane.volmlib.util.mojang;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MojangAssetsTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static byte[] jar(Map<String, byte[]> files, boolean stored) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                ZipEntry entry = new ZipEntry(file.getKey());
                if (stored) {
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(file.getValue().length);
                    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                    crc.update(file.getValue());
                    entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static final class Counting implements MojangAssets.Source {
        private final byte[] data;
        private final AtomicInteger reads = new AtomicInteger();
        private long bytes;

        Counting(byte[] data) {
            this.data = data;
        }

        @Override
        public long size() {
            return data.length;
        }

        @Override
        public byte[] read(long offset, int length) {
            reads.incrementAndGet();
            bytes += length;
            byte[] part = new byte[length];
            System.arraycopy(data, (int) offset, part, 0, length);
            return part;
        }
    }

    private static Map<String, byte[]> sample() {
        Map<String, byte[]> files = new java.util.LinkedHashMap<>();
        files.put("net/minecraft/Main.class", "code".repeat(5000).getBytes(StandardCharsets.UTF_8));
        files.put("assets/minecraft/textures/block/stone.png", "stone".repeat(40).getBytes(StandardCharsets.UTF_8));
        files.put("assets/minecraft/textures/block/dirt.png", "dirt".repeat(40).getBytes(StandardCharsets.UTF_8));
        files.put("assets/minecraft/models/block/stone.json", "{}".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    @Test
    public void fetchReturnsOnlyRequestedEntriesWithoutReadingCode() throws IOException {
        for (boolean stored : new boolean[]{false, true}) {
            Map<String, byte[]> files = sample();
            Counting source = new Counting(jar(files, stored));
            MojangAssets assets = MojangAssets.open(source, folder.newFolder().toPath());
            source.bytes = 0;

            Map<String, byte[]> got = assets.fetch(assets.names("assets/minecraft/textures/"));

            assertEquals(2, got.size());
            assertArrayEquals(files.get("assets/minecraft/textures/block/stone.png"), got.get("assets/minecraft/textures/block/stone.png"));
            assertArrayEquals(files.get("assets/minecraft/textures/block/dirt.png"), got.get("assets/minecraft/textures/block/dirt.png"));
            assertTrue("read code bytes: " + source.bytes, source.bytes < files.get("net/minecraft/Main.class").length);
        }
    }

    @Test
    public void secondOpenServesFromCacheWithoutNetwork() throws IOException {
        Map<String, byte[]> files = sample();
        Path cache = folder.newFolder().toPath();
        Counting first = new Counting(jar(files, false));
        MojangAssets.open(first, cache).fetch(List.of("assets/minecraft/textures/block/stone.png"));

        Counting second = new Counting(jar(files, false));
        MojangAssets again = MojangAssets.open(second, cache);
        Map<String, byte[]> got = again.fetch(List.of("assets/minecraft/textures/block/stone.png"));

        assertEquals(0, second.reads.get());
        assertArrayEquals(files.get("assets/minecraft/textures/block/stone.png"), got.get("assets/minecraft/textures/block/stone.png"));
    }

    @Test
    public void corruptCachedFileIsFetchedAgain() throws IOException {
        Map<String, byte[]> files = sample();
        Path cache = folder.newFolder().toPath();
        String name = "assets/minecraft/textures/block/dirt.png";
        MojangAssets.open(new Counting(jar(files, false)), cache).fetch(List.of(name));
        Files.write(cache.resolve("files").resolve(name), new byte[]{1, 2, 3});

        Map<String, byte[]> got = MojangAssets.open(new Counting(jar(files, false)), cache).fetch(List.of(name));

        assertArrayEquals(files.get(name), got.get(name));
    }

    @Test
    public void unknownAndUnsafeNamesAreRejected() throws IOException {
        MojangAssets assets = MojangAssets.open(new Counting(jar(sample(), false)), folder.newFolder().toPath());
        assertFalse(assets.names("").contains("../escape"));
        assertThrows(IOException.class, () -> assets.fetch(List.of("assets/minecraft/missing.png")));
    }

    @Test
    public void corruptRemoteDataFailsChecksum() throws IOException {
        byte[] data = jar(sample(), true);
        String name = "assets/minecraft/textures/block/stone.png";
        int at = indexOf(data, "stonestone".getBytes(StandardCharsets.UTF_8));
        Counting clean = new Counting(data);
        MojangAssets assets = MojangAssets.open(clean, folder.newFolder().toPath());
        data[at] ^= 1;
        assertThrows(IOException.class, () -> assets.fetch(List.of(name)));
    }

    @Test
    public void freshLatestReleaseIsReadWithoutNetwork() throws IOException {
        Path cache = folder.newFolder().toPath();
        Files.writeString(cache.resolve("latest-release.txt"), "26.4.1\n");
        assertEquals("26.4.1", MojangAssets.latestRelease(cache));
    }

    private static int indexOf(byte[] data, byte[] needle) {
        outer:
        for (int i = 0; i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new IllegalStateException();
    }
}
