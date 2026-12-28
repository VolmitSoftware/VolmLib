package art.arcane.volmlib.util.editor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** A {@link DurableWrite} for products without one of their own. */
public final class DurableFiles {
    private DurableFiles() {}

    /** Creates the folder when missing. The old file stays whole until the new one is on disk. */
    public static void replace(Path file, byte[] content) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, "." + file.getFileName() + "-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(content);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        // Windows opens no directories.
        try (FileChannel entry = FileChannel.open(folder, StandardOpenOption.READ)) { entry.force(true); }
        catch (IOException unsupported) { /* The move is on disk with the file system's next journal write. */ }
    }
}
