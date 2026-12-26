package art.arcane.volmlib.util.io;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * What the file system records about a file, read without opening it. On Linux and macOS the signature includes the
 * inode change time, which every write moves and tools that restore a file's date cannot set back.
 */
public record FileStamp(String signature, long modifiedMillis) {
    private static final FileStamp MISSING = new FileStamp("missing", Long.MIN_VALUE);
    private static final FileStamp UNREADABLE = new FileStamp("unreadable", Long.MIN_VALUE);
    private static final boolean CHANGE_TIME_AVAILABLE =
            FileSystems.getDefault().supportedFileAttributeViews().contains("unix");
    /** FAT and some network shares round file times to two seconds. */
    private static final long COARSEST_FILE_TIME_MILLIS = 2_000L;

    public static FileStamp of(File file, LinkOption... options) {
        if (file == null) {
            return MISSING;
        }
        try {
            return CHANGE_TIME_AVAILABLE ? withChangeTime(file.toPath(), options) : basic(file.toPath(), options);
        } catch (NoSuchFileException missing) {
            return MISSING;
        } catch (IOException | SecurityException unreadable) {
            return file.exists() ? UNREADABLE : MISSING;
        }
    }

    /**
     * Whether a write after {@code checkedMillis} could have left this modification time unchanged, so that only the
     * content can tell. Times in the future come from another clock and say nothing.
     */
    public boolean canHideLaterWrite(long checkedMillis, long nowMillis) {
        return modifiedMillis >= checkedMillis - COARSEST_FILE_TIME_MILLIS
                && modifiedMillis <= nowMillis + COARSEST_FILE_TIME_MILLIS;
    }

    private static FileStamp withChangeTime(Path path, LinkOption... options) throws IOException {
        Map<String, Object> attributes = Files.readAttributes(path, "unix:lastModifiedTime,size,fileKey,ctime",
                options);
        FileTime modified = (FileTime) attributes.get("lastModifiedTime");
        FileTime changed = (FileTime) attributes.get("ctime");
        return new FileStamp(nanos(modified) + ":" + attributes.get("size") + ":" + attributes.get("fileKey")
                + ":" + nanos(changed), modified.toMillis());
    }

    private static FileStamp basic(Path path, LinkOption... options) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, options);
        FileTime modified = attributes.lastModifiedTime();
        return new FileStamp(nanos(modified) + ":" + attributes.size() + ":" + attributes.fileKey(),
                modified.toMillis());
    }

    private static long nanos(FileTime time) {
        return time.to(TimeUnit.NANOSECONDS);
    }
}
