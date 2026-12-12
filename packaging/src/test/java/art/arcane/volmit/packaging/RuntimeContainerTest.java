package art.arcane.volmit.packaging;

import art.arcane.volmit.packaging.runtime.RuntimeContainer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
