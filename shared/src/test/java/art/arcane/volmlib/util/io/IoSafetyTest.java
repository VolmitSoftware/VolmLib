package art.arcane.volmlib.util.io;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class IoSafetyTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void blockedFileLockEmitsOneBrandedWarningBeforeTimeout() throws Exception {
        File file = temporaryFolder.newFile("locked.bin");
        List<LogRecord> records = new ArrayList<LogRecord>();
        Logger logger = Logger.getLogger("VolmLib");
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        boolean parentHandlers = logger.getUseParentHandlers();
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
        try (FileChannel owner = FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileChannel contender = FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock ignored = owner.lock()) {
            try {
                IO.lock(contender, 0L, 20L, 1L);
                fail("Expected file-lock timeout");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("Timed out waiting for file lock"));
            }
        } finally {
            logger.removeHandler(handler);
            logger.setUseParentHandlers(parentHandlers);
        }

        assertEquals(1L, records.stream()
                .filter(record -> record.getMessage().startsWith("[VolmLib/IO]"))
                .count());
    }

    @Test
    public void recursiveDeleteDoesNotFollowDirectorySymlinks() throws Exception {
        File outside = temporaryFolder.newFolder("outside");
        File retained = new File(outside, "retained.txt");
        Files.writeString(retained.toPath(), "retained", StandardCharsets.UTF_8);
        File managed = temporaryFolder.newFolder("managed");
        File link = new File(managed, "link");
        Files.createSymbolicLink(link.toPath(), outside.toPath());

        IO.delete(managed);

        assertFalse(managed.exists());
        assertTrue(retained.isFile());
    }
}
