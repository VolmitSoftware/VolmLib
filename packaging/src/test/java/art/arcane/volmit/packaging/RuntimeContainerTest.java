package art.arcane.volmit.packaging;

import art.arcane.volmit.packaging.runtime.RuntimeBands;
import art.arcane.volmit.packaging.runtime.RuntimeContainer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeContainerTest {
    private static final List<Class<?>> CLASSES = List.of(PackedJar.class, ShrinkRules.class, JarShrinker.class,
            RuntimeContainer.class, PackagingArtifact.class, RuntimeContainerTest.class);

    @Test
    void bandedContainerPreservesEveryEntryAndIsDeterministic() throws IOException {
        var entries = sample();
        entries.add(Map.entry("bands/Codec.class", classBytes(RuntimeBands.class)));
        entries.add(Map.entry("zero.bin", new byte[0]));
        byte[] original = RuntimeContainer.encode(entries);
        byte[] banded = RuntimeBands.encode(original);
        assertEquals(0x56504B34, ByteBuffer.wrap(banded).getInt());
        assertArrayEquals(banded, RuntimeBands.encode(original));
        var restored = RuntimeContainer.decode(new ByteArrayInputStream(banded));
        assertArrayEquals(original, RuntimeContainer.encode(restored));
    }

    @Test
    void rejectsBrokenDirectoriesAndExtraOrTruncatedBandData() throws IOException {
        byte[] bytes = RuntimeBands.encode(RuntimeContainer.encode(sample()));
        for (int length : new int[]{0, 3, 8, 1027, bytes.length / 2, bytes.length - 1, bytes.length + 1}) {
            byte[] changed = Arrays.copyOf(bytes, length);
            assertThrows(IOException.class, () -> RuntimeContainer.decode(new ByteArrayInputStream(changed)));
        }
        for (int length : new int[]{-1, 0, 7, 9, Integer.MAX_VALUE}) {
            byte[] changed = bytes.clone();
            ByteBuffer.wrap(changed).putInt(4, length);
            assertThrows(IOException.class, () -> RuntimeContainer.decode(new ByteArrayInputStream(changed)));
        }
        byte[] invalid = bytes.clone();
        ByteBuffer.wrap(invalid).putInt(1028, 0x56504B34);
        assertThrows(IOException.class, () -> RuntimeContainer.decode(new ByteArrayInputStream(invalid)));
    }

    @Test
    void decodesEveryEntryInTheOrderItWasEncoded() throws IOException {
        List<Map.Entry<String, byte[]>> entries = sample();

        List<Map.Entry<String, byte[]>> decoded = RuntimeContainer.decode(new ByteArrayInputStream(RuntimeContainer.encode(entries)));

        assertEquals(entries.size(), decoded.size());
        for (int index = 0; index < entries.size(); index++) {
            assertEquals(entries.get(index).getKey(), decoded.get(index).getKey());
            assertArrayEquals(entries.get(index).getValue(), decoded.get(index).getValue(), entries.get(index).getKey());
        }
    }

    @Test
    void storesEachClassStringOnce() throws IOException {
        List<Map.Entry<String, byte[]>> entries = sample();
        List<Map.Entry<String, byte[]>> twice = new ArrayList<>(entries);
        long expected = 0;
        for (Map.Entry<String, byte[]> entry : entries) {
            String copy = "copy/" + entry.getKey();
            twice.add(Map.entry(copy, entry.getValue()));
            expected += 2 + copy.length() + 8 + entry.getValue().length - savedByStringIds(entry.getKey(), entry.getValue());
        }

        int once = RuntimeContainer.encode(entries).length;
        int doubled = RuntimeContainer.encode(twice).length;

        assertEquals(expected, doubled - once);
    }

    @Test
    void rejectsAClassStringOutsideTheTable() throws IOException {
        byte[] container = RuntimeContainer.encode(List.of(Map.entry("test/Only.class", classBytes(RuntimeContainerTest.class))));
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(container));
        input.readInt();
        input.readInt();
        input.readUTF();
        input.readInt();
        input.readInt();
        int strings = input.readInt();
        for (int index = 0; index < strings; index++) {
            input.readUnsignedByte();
            input.skipNBytes(input.readUnsignedShort());
        }
        input.skipNBytes(10);
        for (int tag = input.readUnsignedByte(); tag != 1; tag = input.readUnsignedByte()) {
            input.skipNBytes(switch (tag) {
                case 5, 6 -> 8;
                case 3, 4, 9, 10, 11, 12, 17, 18 -> 4;
                case 15 -> 3;
                default -> 2;
            });
        }
        int id = container.length - input.available();
        container[id] = (byte) 0xFF;
        container[id + 1] = (byte) 0xFF;
        container[id + 2] = (byte) 0xFF;

        assertThrows(IOException.class, () -> RuntimeContainer.decode(new ByteArrayInputStream(container)));
    }

    private static List<Map.Entry<String, byte[]>> sample() throws IOException {
        List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
        entries.add(Map.entry("assets/readme.txt", "not a class\n".getBytes(StandardCharsets.UTF_8)));
        for (Class<?> type : CLASSES) {
            entries.add(Map.entry(type.getName().replace('.', '/') + ".class", classBytes(type)));
        }
        entries.add(Map.entry("broken/Truncated.class", new byte[]{(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 61, 0, 9, 1}));
        return entries;
    }

    private static byte[] classBytes(Class<?> type) throws IOException {
        try (InputStream input = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            return input.readAllBytes();
        }
    }

    /** What a class's pool sheds when each Utf8 constant (tag, length, bytes) becomes a tag and a three-byte id. */
    private static long savedByStringIds(String name, byte[] content) {
        if (!name.endsWith(".class") || name.startsWith("broken/")) {
            return 0;
        }
        long saved = 0;
        int count = ((content[8] & 0xFF) << 8) | (content[9] & 0xFF);
        int position = 10;
        for (int index = 1; index < count; index++) {
            int tag = content[position] & 0xFF;
            int size = switch (tag) {
                case 1 -> 3 + (((content[position + 1] & 0xFF) << 8) | (content[position + 2] & 0xFF));
                case 5, 6 -> 9;
                case 3, 4, 9, 10, 11, 12, 17, 18 -> 5;
                case 15 -> 4;
                default -> 3;
            };
            if (tag == 1) {
                saved += size - 4;
            }
            if (tag == 5 || tag == 6) {
                index++;
            }
            position += size;
        }
        return saved;
    }
}
