package art.arcane.volmit.packaging.runtime;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.CRC32;

/**
 * The compact runtime payload: one name table, one string table, then the head of every entry, then the rest of every
 * entry, with no zip headers, and without the entries the outer jar already holds. A class's head is its constant pool,
 * and other entries have none: pools kept together and code kept together compress smaller than whole classes in a row.
 * Every distinct Utf8 constant is stored once, sorted and front-coded, and a pool names it by its three-byte position in
 * that table; the same string in thousands of classes then costs three identical bytes instead of an XZ match each time.
 * The runtime rebuilds an ordinary stored jar from it and those outer entries on first start, so the loaded jar holds
 * exactly what the packer started from.
 */
public final class RuntimeContainer {
    public static final String ENTRY = "META-INF/volmit/runtime.xz";
    private static final String METADATA = "META-INF/volmit/runtime.properties";
    static final int MAGIC = 0x56504B33;
    private static final int MAXIMUM_ENTRIES = 0xFFFF;
    private static final int MAXIMUM_STRINGS = 0xFFFFFF;
    private static final int MAXIMUM_SHARED_PREFIX = 0xFF;
    static final long MAXIMUM_BYTES = 256L * 1024 * 1024;

    private RuntimeContainer() {
    }

    /** Encodes {@code entries} in name order; the packer XZ-compresses the result. */
    public static byte[] encode(SortedMap<String, byte[]> entries) throws IOException {
        return encode(new ArrayList<>(entries.entrySet()));
    }

    /** Encodes {@code entries} in the given order, which the runtime keeps; names must be unique. */
    public static byte[] encode(List<Map.Entry<String, byte[]>> entries) throws IOException {
        if (entries.size() > MAXIMUM_ENTRIES) {
            throw new IOException("Embedded runtime has more than " + MAXIMUM_ENTRIES + " entries");
        }
        int[] heads = new int[entries.size()];
        TreeMap<String, Integer> strings = new TreeMap<>();
        for (int index = 0; index < heads.length; index++) {
            Map.Entry<String, byte[]> entry = entries.get(index);
            heads[index] = head(entry.getKey(), entry.getValue());
            collectStrings(entry.getValue(), heads[index], strings);
        }
        if (strings.size() > MAXIMUM_STRINGS) {
            throw new IOException("Embedded runtime has more than " + MAXIMUM_STRINGS + " distinct class strings");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            output.writeInt(entries.size());
            Set<String> names = new HashSet<>();
            for (int index = 0; index < heads.length; index++) {
                Map.Entry<String, byte[]> entry = entries.get(index);
                requireName(entry.getKey());
                if (!names.add(entry.getKey())) {
                    throw new IOException("Embedded runtime repeats an entry: " + entry.getKey());
                }
                output.writeUTF(entry.getKey());
                output.writeInt(entry.getValue().length);
                output.writeInt(heads[index]);
            }
            output.writeInt(strings.size());
            String previous = "";
            for (Map.Entry<String, Integer> string : strings.entrySet()) {
                String value = string.getKey();
                int limit = Math.min(MAXIMUM_SHARED_PREFIX, Math.min(previous.length(), value.length()));
                int shared = 0;
                while (shared < limit && previous.charAt(shared) == value.charAt(shared)) {
                    shared++;
                }
                output.writeByte(shared);
                output.writeShort(value.length() - shared);
                output.write(value.substring(shared).getBytes(StandardCharsets.ISO_8859_1));
                previous = value;
            }
            int position = 0;
            for (Map.Entry<String, Integer> string : strings.entrySet()) {
                string.setValue(position++);
            }
            for (int index = 0; index < heads.length; index++) {
                writeHead(entries.get(index).getValue(), heads[index], strings, output);
            }
            for (int index = 0; index < heads.length; index++) {
                byte[] content = entries.get(index).getValue();
                output.write(content, heads[index], content.length - heads[index]);
            }
        }
        return bytes.toByteArray();
    }

    /** Every entry of a decompressed container, in container order, without checking its digest. */
    public static List<Map.Entry<String, byte[]>> decode(InputStream container) throws IOException {
        List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
        readEntries(new DataInputStream(container), new HashSet<>(), (name, content) -> entries.add(Map.entry(name, content)));
        return entries;
    }

    /** Whether {@code jar} was fully written by {@link #restore}: its digest file matches its bytes. */
    public static boolean reusable(Path jar) throws IOException {
        Path digestFile = digestFile(jar);
        if (!Files.isRegularFile(jar) || !Files.isRegularFile(digestFile) || Files.size(jar) > MAXIMUM_BYTES
                || Files.size(digestFile) != 64) {
            return false;
        }
        MessageDigest digest = digest();
        try (InputStream input = new DigestInputStream(Files.newInputStream(jar), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest())
                .equals(new String(Files.readAllBytes(digestFile), StandardCharsets.US_ASCII));
    }

    /**
     * Writes the runtime jar to {@code target} from the decompressed {@code container} and the entries of {@code outer}.
     * Nothing is moved into place unless the container's SHA-256 equals {@code expectedHash}.
     */
    public static void restore(InputStream container, JarFile outer, Path target, String expectedHash) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), ".runtime-", ".jar");
        Path temporaryDigest = Files.createTempFile(target.toAbsolutePath().getParent(), ".runtime-", ".sha256");
        try {
            String jarHash;
            try (OutputStream file = new BufferedOutputStream(Files.newOutputStream(temporary), 65536)) {
                StoredJar jar = new StoredJar(file);
                read(container, outer, expectedHash, jar);
                jarHash = jar.finish();
            }
            Files.writeString(temporaryDigest, jarHash, StandardCharsets.US_ASCII);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporaryDigest, digestFile(target), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
            Files.deleteIfExists(temporaryDigest);
        }
    }

    /**
     * Calls {@code sink} for every runtime entry: the container's entries in order, then the outer jar's entries in
     * name order, skipping the payload, its metadata and any name the container already holds. The checksum is checked
     * after the container's entries and before the outer ones; on failure the caller must discard what it received.
     */
    public static void read(InputStream container, JarFile outer, String expectedHash, EntrySink sink) throws IOException {
        MessageDigest digest = digest();
        Set<String> seen = new HashSet<>();
        readEntries(new DataInputStream(new DigestInputStream(container, digest)), seen, sink);
        if (!HexFormat.of().formatHex(digest.digest()).equals(expectedHash)) {
            throw new IOException("Embedded runtime checksum does not match");
        }
        List<String> outerNames = new ArrayList<>();
        for (JarEntry entry : outer.stream().toList()) {
            String name = entry.getName();
            if (!entry.isDirectory() && !seen.contains(name) && !name.equals(ENTRY)
                    && !name.equals(METADATA)) {
                outerNames.add(name);
            }
        }
        outerNames.sort(null);
        for (String name : outerNames) {
            try (InputStream entry = outer.getInputStream(outer.getJarEntry(name))) {
                sink.accept(name, entry.readNBytes((int) MAXIMUM_BYTES));
            }
        }
    }

    private static void readEntries(DataInputStream input, Set<String> seen, EntrySink sink) throws IOException {
        input = RuntimeBands.open(input);
        if (input.readInt() != MAGIC) {
            throw new IOException("Embedded runtime container has an unknown format");
        }
        int count = input.readInt();
        if (count < 0 || count > MAXIMUM_ENTRIES) {
            throw new IOException("Embedded runtime container has an invalid entry count");
        }
        List<String> names = new ArrayList<>(count);
        int[] sizes = new int[count];
        int[] heads = new int[count];
        long total = 0;
        for (int index = 0; index < count; index++) {
            String name = input.readUTF();
            requireName(name);
            if (!seen.add(name)) {
                throw new IOException("Embedded runtime container repeats an entry: " + name);
            }
            names.add(name);
            sizes[index] = input.readInt();
            total += sizes[index];
            if (sizes[index] < 0 || total > MAXIMUM_BYTES) {
                throw new IOException("Embedded runtime exceeds the size limit");
            }
            heads[index] = input.readInt();
            if (heads[index] < 0 || heads[index] > sizes[index]) {
                throw new IOException("Embedded runtime container has an invalid entry head");
            }
        }
        int stringCount = input.readInt();
        if (stringCount < 0 || stringCount > MAXIMUM_STRINGS) {
            throw new IOException("Embedded runtime container has an invalid string count");
        }
        byte[][] strings = new byte[stringCount][];
        byte[] previous = new byte[0];
        for (int index = 0; index < stringCount; index++) {
            int shared = input.readUnsignedByte();
            int rest = input.readUnsignedShort();
            if (shared > previous.length || shared + rest > 0xFFFF) {
                throw new IOException("Embedded runtime container has an invalid string");
            }
            byte[] value = Arrays.copyOf(previous, shared + rest);
            input.readFully(value, shared, rest);
            strings[index] = value;
            previous = value;
        }
        byte[][] contents = new byte[count][];
        for (int index = 0; index < count; index++) {
            contents[index] = new byte[sizes[index]];
            readHead(input, contents[index], heads[index], strings);
        }
        for (int index = 0; index < count; index++) {
            int rest = sizes[index] - heads[index];
            if (input.readNBytes(contents[index], heads[index], rest) != rest) {
                throw new IOException("Embedded runtime container is truncated");
            }
            sink.accept(names.get(index), contents[index]);
            contents[index] = null;
        }
        if (input.read() != -1) {
            throw new IOException("Embedded runtime container has trailing data");
        }
    }

    /** Adds each Utf8 constant of a class's pool, as Latin-1 text so every byte maps to one char, to {@code strings}. */
    private static void collectStrings(byte[] content, int head, Map<String, Integer> strings) {
        if (head == 0) {
            return;
        }
        int count = ((content[8] & 0xFF) << 8) | (content[9] & 0xFF);
        int position = 10;
        for (int index = 1; index < count; index++) {
            int tag = content[position] & 0xFF;
            if (tag == 1) {
                int length = ((content[position + 1] & 0xFF) << 8) | (content[position + 2] & 0xFF);
                strings.putIfAbsent(new String(content, position + 3, length, StandardCharsets.ISO_8859_1), 0);
            }
            if (tag == 5 || tag == 6) {
                index++;
            }
            position += constantSize(content, position);
        }
    }

    private static void writeHead(byte[] content, int head, Map<String, Integer> strings, DataOutputStream output)
            throws IOException {
        if (head == 0) {
            return;
        }
        output.write(content, 0, 10);
        int count = ((content[8] & 0xFF) << 8) | (content[9] & 0xFF);
        int position = 10;
        for (int index = 1; index < count; index++) {
            int tag = content[position] & 0xFF;
            int size = constantSize(content, position);
            if (tag == 1) {
                int id = strings.get(new String(content, position + 3, size - 3, StandardCharsets.ISO_8859_1));
                output.writeByte(1);
                output.writeByte(id >>> 16);
                output.writeShort(id);
            } else {
                output.write(content, position, size);
            }
            if (tag == 5 || tag == 6) {
                index++;
            }
            position += size;
        }
    }

    /** Rebuilds the first {@code head} bytes of {@code content}, its header and constant pool, from {@link #writeHead}. */
    private static void readHead(DataInputStream input, byte[] content, int head, byte[][] strings) throws IOException {
        if (head == 0) {
            return;
        }
        if (head < 10) {
            throw new IOException("Embedded runtime container has an invalid entry head");
        }
        input.readFully(content, 0, 10);
        int count = ((content[8] & 0xFF) << 8) | (content[9] & 0xFF);
        int position = 10;
        for (int index = 1; index < count; index++) {
            int tag = input.readUnsignedByte();
            if (tag == 1) {
                int id = (input.readUnsignedByte() << 16) | input.readUnsignedShort();
                if (id >= strings.length || position + 3 + strings[id].length > head) {
                    throw new IOException("Embedded runtime container has an invalid class string");
                }
                byte[] value = strings[id];
                content[position] = 1;
                content[position + 1] = (byte) (value.length >>> 8);
                content[position + 2] = (byte) value.length;
                System.arraycopy(value, 0, content, position + 3, value.length);
                position += 3 + value.length;
                continue;
            }
            int size = switch (tag) {
                case 3, 4, 9, 10, 11, 12, 17, 18 -> 5;
                case 5, 6 -> 9;
                case 7, 8, 16, 19, 20 -> 3;
                case 15 -> 4;
                default -> throw new IOException("Embedded runtime container has an invalid constant");
            };
            if (position + size > head) {
                throw new IOException("Embedded runtime container has an invalid entry head");
            }
            content[position] = (byte) tag;
            input.readFully(content, position + 1, size - 1);
            if (tag == 5 || tag == 6) {
                index++;
            }
            position += size;
        }
        if (position != head) {
            throw new IOException("Embedded runtime container has an invalid entry head");
        }
    }

    private static int constantSize(byte[] content, int position) {
        return switch (content[position] & 0xFF) {
            case 1 -> 3 + (((content[position + 1] & 0xFF) << 8) | (content[position + 2] & 0xFF));
            case 3, 4, 9, 10, 11, 12, 17, 18 -> 5;
            case 5, 6 -> 9;
            case 7, 8, 16, 19, 20 -> 3;
            case 15 -> 4;
            default -> throw new IllegalArgumentException("Not a constant pool tag");
        };
    }

    /** The length of a class's header and constant pool, or 0 when {@code content} is not a class this can parse. */
    static int head(String name, byte[] content) {
        if (!name.endsWith(".class") || content.length < 10) {
            return 0;
        }
        int count = ((content[8] & 0xFF) << 8) | (content[9] & 0xFF);
        int position = 10;
        for (int index = 1; index < count; index++) {
            if (position >= content.length) {
                return 0;
            }
            int tag = content[position] & 0xFF;
            switch (tag) {
                case 1 -> {
                    if (position + 3 > content.length) {
                        return 0;
                    }
                    position += 3 + (((content[position + 1] & 0xFF) << 8) | (content[position + 2] & 0xFF));
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> position += 5;
                case 5, 6 -> {
                    position += 9;
                    index++;
                }
                case 7, 8, 16, 19, 20 -> position += 3;
                case 15 -> position += 4;
                default -> {
                    return 0;
                }
            }
        }
        return position <= content.length ? position : 0;
    }

    private static void requireName(String name) throws IOException {
        if (name.isEmpty() || name.startsWith("/") || name.endsWith("/") || name.contains("\\")
                || name.equals("..") || name.startsWith("../") || name.contains("/../") || name.endsWith("/..")) {
            throw new IOException("Embedded runtime container has an unsafe entry name: " + name);
        }
    }

    private static Path digestFile(Path jar) {
        return jar.resolveSibling(jar.getFileName() + ".sha256");
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is unavailable", failure);
        }
    }

    @FunctionalInterface
    public interface EntrySink {
        void accept(String name, byte[] content) throws IOException;
    }

    /** A zip of stored entries with fixed timestamps, written without java.util.zip so its bytes never vary. */
    private static final class StoredJar implements EntrySink {
        private static final int DOS_DATE = 0x21;
        private static final int UTF8_NAMES = 0x0800;
        private final DigestOutputStream output;
        private final ByteArrayOutputStream directory = new ByteArrayOutputStream();
        private long offset;
        private int entries;

        StoredJar(OutputStream output) {
            this.output = new DigestOutputStream(output, digest());
        }

        @Override
        public void accept(String name, byte[] content) throws IOException {
            if (++entries > MAXIMUM_ENTRIES) {
                throw new IOException("Embedded runtime has more than " + MAXIMUM_ENTRIES + " entries");
            }
            byte[] encodedName = name.getBytes(StandardCharsets.UTF_8);
            CRC32 crc = new CRC32();
            crc.update(content);
            long header = offset;
            write(output, 0x04034B50, 4);
            write(output, 10, 2);
            write(output, UTF8_NAMES, 2);
            write(output, 0, 2);
            write(output, 0, 2);
            write(output, DOS_DATE, 2);
            write(output, crc.getValue(), 4);
            write(output, content.length, 4);
            write(output, content.length, 4);
            write(output, encodedName.length, 2);
            write(output, 0, 2);
            output.write(encodedName);
            output.write(content);
            offset += 30L + encodedName.length + content.length;
            if (offset > MAXIMUM_BYTES) {
                throw new IOException("Embedded runtime exceeds the size limit");
            }
            write(directory, 0x02014B50, 4);
            write(directory, 20, 2);
            write(directory, 10, 2);
            write(directory, UTF8_NAMES, 2);
            write(directory, 0, 2);
            write(directory, 0, 2);
            write(directory, DOS_DATE, 2);
            write(directory, crc.getValue(), 4);
            write(directory, content.length, 4);
            write(directory, content.length, 4);
            write(directory, encodedName.length, 2);
            write(directory, 0, 2);
            write(directory, 0, 2);
            write(directory, 0, 2);
            write(directory, 0, 2);
            write(directory, 0, 4);
            write(directory, header, 4);
            directory.write(encodedName);
        }

        String finish() throws IOException {
            directory.writeTo(output);
            write(output, 0x06054B50, 4);
            write(output, 0, 2);
            write(output, 0, 2);
            write(output, entries, 2);
            write(output, entries, 2);
            write(output, directory.size(), 4);
            write(output, offset, 4);
            write(output, 0, 2);
            output.flush();
            return HexFormat.of().formatHex(output.getMessageDigest().digest());
        }

        private static void write(OutputStream output, long value, int bytes) throws IOException {
            for (int index = 0; index < bytes; index++) {
                output.write((int) (value >>> (8 * index)) & 0xFF);
            }
        }
    }
}
