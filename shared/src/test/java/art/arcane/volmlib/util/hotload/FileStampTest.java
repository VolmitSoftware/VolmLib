package art.arcane.volmlib.util.hotload;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class FileStampTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void untouchedFileKeepsItsSignature() throws IOException {
        File file = write("untouched.toml", "value = 1\n");

        assertEquals(FileStamp.of(file), FileStamp.of(file));
    }

    @Test
    public void absentFileIsMissing() {
        assertEquals("missing", FileStamp.of(new File(temporaryFolder.getRoot(), "absent.toml")).signature());
        assertEquals("missing", FileStamp.of(null).signature());
    }

    @Test
    public void editWithRestoredTimeAndSameSizeChangesTheSignature() throws Exception {
        Assume.assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("unix"));
        File file = write("restored.toml", "value = 1\n");
        FileTime hourAgo = FileTime.fromMillis(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1L));
        Files.setLastModifiedTime(file.toPath(), hourAgo);
        FileStamp before = FileStamp.of(file);

        Thread.sleep(20L);
        Files.writeString(file.toPath(), "value = 2\n", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(file.toPath(), hourAgo);

        FileStamp after = FileStamp.of(file);
        assertEquals(before.modifiedMillis(), after.modifiedMillis());
        assertNotEquals(before.signature(), after.signature());
    }

    @Test
    public void timesWithinOneMillisecondDiffer() throws IOException {
        File file = write("precise.toml", "value = 1\n");
        FileTime first = FileTime.from(Instant.ofEpochSecond(1_700_000_000L, 123_100_000L));
        FileTime second = FileTime.from(Instant.ofEpochSecond(1_700_000_000L, 123_900_000L));
        Files.setLastModifiedTime(file.toPath(), first);
        Assume.assumeTrue(Files.getLastModifiedTime(file.toPath()).equals(first));
        String before = FileStamp.of(file).signature();

        Files.setLastModifiedTime(file.toPath(), second);

        assertNotEquals(before, FileStamp.of(file).signature());
    }

    @Test
    public void onlyTimesNearTheLastCheckCanHideALaterWrite() {
        long checked = 1_000_000L;
        long now = checked + 5_000L;

        assertTrue(new FileStamp("a", checked + 100L).canHideLaterWrite(checked, now));
        assertTrue(new FileStamp("a", checked - 1_500L).canHideLaterWrite(checked, now));
        assertFalse(new FileStamp("a", checked - 2_500L).canHideLaterWrite(checked, now));
        assertFalse(new FileStamp("a", now + 60_000L).canHideLaterWrite(checked, now));
        assertFalse(FileStamp.of(null).canHideLaterWrite(checked, now));
    }

    private File write(String name, String content) throws IOException {
        File file = temporaryFolder.newFile(name);
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
        return file;
    }
}
