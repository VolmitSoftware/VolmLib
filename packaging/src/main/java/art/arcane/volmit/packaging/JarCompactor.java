package art.arcane.volmit.packaging;

import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.File;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;

public final class JarCompactor {
    private static final int BUFFER_BYTES = 64 * 1024;

    private JarCompactor() {
    }

    public static void compact(File artifact, CompactionOptions options) throws IOException {
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(options, "options");
        Path source = artifact.toPath().toAbsolutePath();
        if (!Files.isRegularFile(source)) {
            throw new IOException("Cannot compact missing jar artifact: " + source);
        }
        boolean posix = source.getFileSystem().supportedFileAttributeViews().contains("posix");
        // Created like any new file (the umask applies), not owner-only like a plain temporary file. The jar ends with
        // that mode either way: tools that write through temporary files leave owner-only jars, and writing over an
        // existing jar keeps its mode, so a copied mode would stick through every later build.
        FileAttribute<?>[] attributes = posix
                ? new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-rw-rw-"))}
                : new FileAttribute<?>[0];
        Path temporary = Files.createTempFile(source.getParent(), artifact.getName(), ".compact", attributes);
        try {
            Map<String, EntryIdentity> expected = rewrite(source, temporary, options);
            verify(temporary, expected);
            if (Files.size(temporary) < Files.size(source)) {
                Files.move(temporary, source, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else if (posix) {
                Files.setPosixFilePermissions(source, Files.getPosixFilePermissions(temporary));
            }
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
        Files.deleteIfExists(temporary);
    }

    private static Map<String, EntryIdentity> rewrite(Path source, Path destination, CompactionOptions options)
            throws IOException {
        Map<String, EntryIdentity> expected = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        byte[] buffer = new byte[BUFFER_BYTES];
        ReleaseDeflater releaseDeflater = options.releaseCompression()
                ? new ReleaseDeflater(options.compressionCache()) : null;
        try (ZipFile input = ZipFile.builder().setPath(source).get();
             ZipArchiveOutputStream output = new ZipArchiveOutputStream(destination);
             JarFile archiveMetadata = new JarFile(source.toFile(), false)) {
            if (!output.isSeekable()) {
                throw new IOException("Jar compaction requires seekable output.");
            }
            output.setLevel(9);
            output.setUseZip64(Zip64Mode.AsNeeded);
            output.setCreateUnicodeExtraFields(ZipArchiveOutputStream.UnicodeExtraFieldPolicy.NEVER);
            if (archiveMetadata.getComment() != null) {
                output.setComment(archiveMetadata.getComment());
            }
            Enumeration<ZipArchiveEntry> entries = input.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                if (!names.add(entry.getName())) {
                    throw new IOException("Duplicate jar entry: " + entry.getName());
                }
                boolean explicitlyRemoved = options.removedEntries().contains(entry.getName());
                if (explicitlyRemoved && entry.isDirectory()) {
                    throw new IOException("Cannot explicitly remove a jar directory: " + entry.getName());
                }
                boolean removed = explicitlyRemoved || options.stripDirectories() && entry.isDirectory()
                        || options.removesPrefixOf(entry.getName());
                if (removed) {
                    copyEntry(input, OutputStream.nullOutputStream(), entry, buffer);
                } else {
                    expected.put(entry.getName(), writeEntry(input, output, entry, buffer, options, releaseDeflater));
                }
            }
        }
        return expected;
    }

    private static EntryIdentity writeEntry(ZipFile input, ZipArchiveOutputStream output, ZipArchiveEntry entry,
                                           byte[] buffer, CompactionOptions options, ReleaseDeflater releaseDeflater)
            throws IOException {
        boolean transformClass = (options.stripLocalVariables() || options.stripParameterNames()
                || options.normalizeClasses()) && entry.getName().endsWith(".class");
        ZipArchiveEntry target = new ZipArchiveEntry(entry);
        target.setMethod(ZipEntry.DEFLATED);
        target.setCompressedSize(-1L);
        if (!transformClass && releaseDeflater == null) {
            output.putArchiveEntry(target);
            EntryIdentity identity = copyEntry(input, output, entry, buffer);
            output.closeArchiveEntry();
            return identity;
        }
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        EntryIdentity originalIdentity = copyEntry(input, source, entry, buffer);
        byte[] original = source.toByteArray();
        byte[] content = original;
        if (transformClass && options.normalizeClasses()) {
            content = LocalVariableStripper.normalize(original, options.stripLocalVariables(),
                    options.stripParameterNames(), options.parameterNameAnnotations());
        } else if (transformClass) {
            content = LocalVariableStripper.strip(original, options.stripLocalVariables(),
                    options.stripParameterNames(), options.parameterNameAnnotations());
        }
        EntryIdentity identity = content == original ? originalIdentity : identity(content);
        target.setSize(identity.size());
        target.setCrc(identity.crc());
        if (releaseDeflater != null) {
            byte[] compressed = releaseDeflater.compress(content);
            target.setCompressedSize(compressed.length);
            output.addRawArchiveEntry(target, new ByteArrayInputStream(compressed));
        } else {
            output.putArchiveEntry(target);
            output.write(content);
            output.closeArchiveEntry();
        }
        return identity;
    }

    private static EntryIdentity identity(byte[] content) {
        CRC32 crc = new CRC32();
        crc.update(content);
        return new EntryIdentity(content.length, crc.getValue(), HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static EntryIdentity copyEntry(ZipFile archive, OutputStream output, ZipArchiveEntry entry, byte[] buffer)
            throws IOException {
        CRC32 crc = new CRC32();
        MessageDigest digest = sha256();
        long size = 0L;
        try (InputStream content = archive.getInputStream(entry)) {
            int read;
            while ((read = content.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                crc.update(buffer, 0, read);
                digest.update(buffer, 0, read);
                size += read;
            }
        }
        if (size != entry.getSize() || crc.getValue() != entry.getCrc()) {
            throw new IOException("Jar entry failed size or CRC verification: " + entry.getName());
        }
        return new EntryIdentity(size, crc.getValue(), HexFormat.of().formatHex(digest.digest()));
    }

    private static void verify(Path candidate, Map<String, EntryIdentity> expected) throws IOException {
        byte[] buffer = new byte[BUFFER_BYTES];
        try (ZipFile archive = ZipFile.builder().setPath(candidate).get()) {
            Enumeration<ZipArchiveEntry> entries = archive.getEntries();
            for (Map.Entry<String, EntryIdentity> expectation : expected.entrySet()) {
                if (!entries.hasMoreElements()) {
                    throw new IOException("Compacted jar is missing entry: " + expectation.getKey());
                }
                ZipArchiveEntry entry = entries.nextElement();
                if (!entry.getName().equals(expectation.getKey())
                        || entry.getGeneralPurposeBit().usesDataDescriptor()
                        || !copyEntry(archive, OutputStream.nullOutputStream(), entry, buffer)
                        .equals(expectation.getValue())) {
                    throw new IOException("Compacted jar changed entry: " + expectation.getKey());
                }
            }
            if (entries.hasMoreElements()) {
                throw new IOException("Compacted jar contains unexpected entries.");
            }
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is unavailable.", failure);
        }
    }

    /**
     * @param removedPrefixes entries, directories included, whose names start with one of these are dropped
     * @param parameterNameAnnotations see {@link LocalVariableStripper#strip}
     * @param normalizeClasses rewrites every class, see {@link LocalVariableStripper#normalize}
     */
    public record CompactionOptions(Set<String> removedEntries, List<String> removedPrefixes, boolean stripDirectories,
                                    boolean stripLocalVariables, boolean stripParameterNames,
                                    Set<String> parameterNameAnnotations, boolean normalizeClasses,
                                    boolean releaseCompression, Path compressionCache) {
        public CompactionOptions {
            removedEntries = Set.copyOf(removedEntries);
            removedPrefixes = List.copyOf(removedPrefixes);
            parameterNameAnnotations = Set.copyOf(parameterNameAnnotations);
            Objects.requireNonNull(compressionCache, "compressionCache");
        }

        boolean removesPrefixOf(String name) {
            for (String prefix : removedPrefixes) {
                if (name.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }

    private record EntryIdentity(long size, long crc, String sha256) {
    }
}
