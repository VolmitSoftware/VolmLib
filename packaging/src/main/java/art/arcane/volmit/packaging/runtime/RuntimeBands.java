package art.arcane.volmit.packaging.runtime;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.SequenceInputStream;
import java.nio.BufferOverflowException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * VPK4 is a reversible permutation of a VPK3 container before XZ compression.
 * A big-endian directory of byte counts precedes the bands, in band number order.
 * Both directions walk the same structure. A field goes from the linear container
 * to its band on write, and from that band back to the container on read.
 * No application classes are loaded or recompiled.
 */
public final class RuntimeBands {
    private static final int MAGIC = 0x56504B34;
    private static final int BAND_COUNT = 256;
    private static final int HEADER = 4 + BAND_COUNT * 4;
    private static final int MAX_BYTES = 256 * 1024 * 1024 - HEADER;

    // Stable wire ids. Each constant kind has two slots starting at CONSTANTS + 2 * tag.
    private static final int CONSTANTS = 12;
    private static final int FIELD = 55;
    private static final int METHOD = 65;
    private static final int CLASS_ATTRIBUTES = 75;
    private static final int CODE_ATTRIBUTES = 80;
    private static final int OPCODES = 98;
    private static final int ATTRIBUTE_BYTES = 110;
    private static final int RESOURCES = 150;
    private static final int CODE = 1;
    private static final int LINES = 2;
    private static final int STACK_MAP = 3;
    private static final String[] ATTRIBUTES = {"", "Code", "LineNumberTable", "StackMapTable",
            "InnerClasses", "BootstrapMethods", "Signature", "RuntimeVisibleAnnotations",
            "Record", "NestMembers", "SourceFile"};

    private final ByteBuffer linear;
    private final ByteBuffer[] bands = new ByteBuffer[BAND_COUNT];
    private final boolean encoding;
    private final int[] lengths = new int[BAND_COUNT];
    private int line;

    private RuntimeBands(byte[] bytes, boolean encoding) {
        this.linear = ByteBuffer.wrap(bytes);
        this.encoding = encoding;
    }

    /** Group similar class files by package and logarithmic size before separating their fields. */
    public static byte[] encode(Map<String, byte[]> entries) throws IOException {
        List<Map.Entry<String, byte[]>> ordered = new ArrayList<>(entries.entrySet());
        ordered.sort(Comparator.<Map.Entry<String, byte[]>, String>comparing(entry ->
                        entry.getKey().substring(entry.getKey().lastIndexOf('.') + 1))
                .thenComparing(entry -> packagePrefix(entry.getKey()))
                .thenComparingInt(entry -> bucket(entry.getValue().length))
                .thenComparingInt(entry -> bucket(RuntimeContainer.head(entry.getKey(), entry.getValue())))
                .thenComparing(Map.Entry::getKey));
        return encode(RuntimeContainer.encode(ordered));
    }

    private static String packagePrefix(String name) {
        int end = -1;
        for (int depth = 0; depth < 4; depth++) {
            end = name.indexOf('/', end + 1);
            if (end < 0) {
                return name;
            }
        }
        return name.substring(0, end);
    }

    private static int bucket(int size) {
        return (int) (StrictMath.log(size + 1.0) * 8);
    }

    /** Two passes size the bands exactly, avoiding a growing buffer per band. */
    public static byte[] encode(byte[] container) throws IOException {
        if (container.length > MAX_BYTES) {
            throw new IOException("Runtime too large for band encoding");
        }
        RuntimeBands codec = new RuntimeBands(container, true);
        codec.transfer();
        ByteBuffer result = ByteBuffer.allocate(HEADER + container.length);
        result.putInt(MAGIC);
        for (int length : codec.lengths) {
            result.putInt(length);
        }
        int offset = HEADER;
        for (int i = 0; i < BAND_COUNT; i++) {
            codec.bands[i] = result.slice(offset, codec.lengths[i]);
            offset += codec.lengths[i];
        }
        codec.linear.rewind();
        codec.transfer();
        return result.array();
    }

    /** The caller digests the complete on-disk representation, including the version and directory. */
    static DataInputStream open(DataInputStream input) throws IOException {
        byte[] prefix = new byte[4];
        input.readFully(prefix);
        if (ByteBuffer.wrap(prefix).getInt() != MAGIC) {
            return new DataInputStream(new SequenceInputStream(new ByteArrayInputStream(prefix), input));
        }
        int[] lengths = new int[BAND_COUNT];
        int size = 0;
        for (int i = 0; i < lengths.length; i++) {
            int length = input.readInt();
            require(length >= 0 && length <= MAX_BYTES - size);
            lengths[i] = length;
            size += length;
        }
        // Read before allocating the destination, so a truncated directory cannot force a full allocation.
        ByteBuffer[] streams = new ByteBuffer[BAND_COUNT];
        for (int i = 0; i < streams.length; i++) {
            byte[] bytes = input.readNBytes(lengths[i]);
            require(bytes.length == lengths[i]);
            streams[i] = ByteBuffer.wrap(bytes);
        }
        require(input.read() == -1);
        RuntimeBands codec = new RuntimeBands(new byte[size], false);
        System.arraycopy(streams, 0, codec.bands, 0, streams.length);
        codec.transfer();
        return new DataInputStream(new ByteArrayInputStream(codec.linear.array()));
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) {
            throw new IOException("Invalid banded runtime container");
        }
    }

    private void transfer() throws IOException {
        try {
            entries();
            require(!linear.hasRemaining());
            for (ByteBuffer band : bands) {
                require(band == null || !band.hasRemaining());
            }
        } catch (BufferUnderflowException | BufferOverflowException | IndexOutOfBoundsException malformed) {
            throw new IOException("Truncated or invalid runtime band", malformed);
        }
    }

    private void entries() throws IOException {
        require(integer(0) == RuntimeContainer.MAGIC);
        int count = integer(0);
        require(count >= 0 && count <= 0xFFFF && count <= linear.remaining() / 10);
        int[] sizes = new int[count];
        int[] heads = new int[count];
        long total = 0;
        for (int i = 0; i < count; i++) {
            copy(1, word(2));
            sizes[i] = integer(3);
            heads[i] = integer(4);
            total += sizes[i];
            require(heads[i] >= 0 && sizes[i] >= heads[i] && total <= RuntimeContainer.MAXIMUM_BYTES);
        }
        byte[] tags = strings();
        byte[][] pools = new byte[count][];
        for (int i = 0; i < count; i++) {
            if (heads[i] != 0) {
                pools[i] = pool(tags, heads[i]);
            }
        }
        for (int i = 0; i < count; i++) {
            int size = sizes[i] - heads[i];
            if (heads[i] == 0) {
                copy(RESOURCES, size);
                continue;
            }
            int start = linear.position();
            line = 0;
            copy(50, 6); // flags, this class and superclass
            copy(51, word(52) * 2);
            members(pools[i], FIELD);
            members(pools[i], METHOD);
            attributes(pools[i], CLASS_ATTRIBUTES);
            require(linear.position() - start == size);
        }
    }

    // Only attribute names affect the layout. Remember their ids without retaining all strings.
    private byte[] strings() throws IOException {
        int count = integer(5);
        require(count >= 0 && count <= 0xFFFFFF && count <= linear.remaining() / 3);
        byte[] tags = new byte[count];
        byte[] prefix = new byte[255];
        int previous = 0;
        for (int i = 0; i < count; i++) {
            int shared = octet(6);
            int rest = word(7);
            require(shared <= previous && shared + rest <= 0xFFFF);
            int start = linear.position();
            copy(8, rest);
            System.arraycopy(linear.array(), start, prefix, shared, Math.min(rest, prefix.length - shared));
            previous = shared + rest;
            if (previous <= prefix.length) {
                String value = new String(prefix, 0, previous, StandardCharsets.ISO_8859_1);
                for (int j = 1; j < ATTRIBUTES.length; j++) {
                    if (ATTRIBUTES[j].equals(value)) {
                        tags[i] = (byte) j;
                        break;
                    }
                }
            }
        }
        return tags;
    }

    private byte[] pool(byte[] tags, int head) throws IOException {
        require(integer(9) == 0xCAFEBABE);
        copy(9, 4);
        int count = word(10);
        require(count > 0 && count <= head && count <= linear.remaining() + 1);
        byte[] pool = new byte[count];
        for (int i = 1; i < count; i++) {
            int tag = octet(11);
            int band = CONSTANTS + 2 * tag;
            // Most constant references point a few slots backwards. Store that distance modulo 2^16.
            switch (tag) {
                case 1 -> pool[i] = tags[(octet(band) << 16) | word(band)];
                case 3, 4 -> copy(band, 4);
                case 5, 6 -> {
                    copy(band, 8);
                    i++;
                }
                case 7, 8, 16, 19, 20 -> delta(band, i);
                case 15 -> {
                    octet(band);
                    delta(band + 1, i);
                }
                case 9, 10, 11, 12, 17, 18 -> {
                    delta(band, tag < 17 ? i : 0);
                    delta(band + 1, i);
                }
                default -> throw new IOException("Unknown constant pool tag " + tag);
            }
        }
        return pool;
    }

    private void members(byte[] pool, int base) throws IOException {
        for (int n = word(base); n > 0; n--) {
            word(base + 1); // flags
            word(base + 5); // name
            word(base + 6); // descriptor
            attributes(pool, base + 2);
        }
    }

    private void attributes(byte[] pool, int base) throws IOException {
        for (int n = word(base); n > 0; n--) {
            int kind = pool[word(base + 1)];
            int length = integer(base + 2);
            int start = linear.position();
            switch (kind) {
                case CODE -> {
                    require(base == METHOD + 2);
                    copy(96, 4);
                    code(integer(97));
                    copy(100, 8 * word(99));
                    attributes(pool, CODE_ATTRIBUTES);
                }
                case LINES -> {
                    int pc = 0;
                    for (int k = word(101); k > 0; k--) {
                        pc = delta(102, pc);
                        line = delta(103, line);
                    }
                }
                case STACK_MAP -> stackMap();
                default -> copy(ATTRIBUTE_BYTES + kind, length);
            }
            require(linear.position() - start == length);
        }
    }

    // JVM Specification 6.5. Each instruction retains its original operand widths and padding.
    private void code(int length) throws IOException {
        require(length > 0 && length <= 65535 && length <= linear.remaining());
        int start = linear.position();
        int end = start + length;
        while (linear.position() < end) {
            int op = octet(OPCODES);
            if (op == 170 || op == 171) {
                copy(170, (start - linear.position()) & 3);
                integer(171);
                if (op == 170) {
                    int low = integer(172);
                    int high = integer(173);
                    long count = (long) high - low + 1;
                    require(count > 0 && count <= (end - linear.position()) / 4);
                    copy(174, (int) count * 4);
                } else {
                    int pairs = integer(175);
                    require(pairs >= 0 && pairs <= (end - linear.position()) / 8);
                    copy(176, pairs * 8);
                }
            } else if (op == 196) {
                copy(178, octet(177) == 132 ? 4 : 2);
            } else if ((op >= 21 && op <= 25) || (op >= 54 && op <= 58)) {
                octet(195);
            } else if (op == 16 || op == 18 || op == 169 || op == 188) {
                octet(op == 16 ? 196 : op == 18 ? 160 : 197);
            } else if (op == 17 || op == 132) {
                word(162);
            } else if (op == 19 || op == 20 || (op >= 178 && op <= 187)
                    || op == 189 || op == 192 || op == 193 || op == 197) {
                word(op + 40);
                if (op == 185 || op == 186) {
                    word(168);
                } else if (op == 197) {
                    octet(169);
                }
            } else if ((op >= 153 && op <= 168) || op == 198 || op == 199) {
                word(179);
            } else if (op == 200 || op == 201) {
                integer(180);
            } else {
                require(op <= 201);
            }
        }
        require(linear.position() == end);
    }

    private void stackMap() throws IOException {
        for (int frames = word(181); frames > 0; frames--) {
            int type = octet(185);
            if (type >= 247) {
                word(186);
            }
            if ((type >= 64 && type <= 127) || type == 247) {
                types(1);
            } else if (type >= 252 && type <= 254) {
                types(type - 251);
            } else if (type == 255) {
                types(word(187));
                types(word(188));
            }
        }
    }

    private void types(int count) {
        for (int i = 0; i < count; i++) {
            int tag = octet(182);
            if (tag == 7) {
                word(183);
            } else if (tag == 8) {
                word(184);
            }
        }
    }

    private int octet(int id) {
        if (encoding) {
            byte value = linear.get();
            if (bands[id] == null) {
                lengths[id]++;
            } else {
                bands[id].put(value);
            }
            return value & 255;
        }
        byte value = bands[id].get();
        linear.put(value);
        return value & 255;
    }

    private int word(int id) {
        return delta(id, 0);
    }

    private int delta(int id, int base) {
        if (encoding) {
            int value = linear.getShort() & 0xFFFF;
            if (bands[id] == null) {
                lengths[id] += 2;
            } else {
                bands[id].putShort((short) (value - base));
            }
            return value;
        }
        short value = (short) (bands[id].getShort() + base);
        linear.putShort(value);
        return value & 0xFFFF;
    }

    private int integer(int id) {
        if (encoding) {
            int value = linear.getInt();
            if (bands[id] == null) {
                lengths[id] += 4;
            } else {
                bands[id].putInt(value);
            }
            return value;
        }
        int value = bands[id].getInt();
        linear.putInt(value);
        return value;
    }

    private void copy(int id, int length) throws IOException {
        require(length >= 0 && length <= linear.remaining());
        if (encoding && bands[id] == null) {
            lengths[id] += length;
        } else {
            ByteBuffer band = bands[id];
            require(length <= band.remaining());
            if (encoding) {
                band.put(linear.array(), linear.position(), length);
            } else {
                linear.put(band.array(), band.position(), length);
                band.position(band.position() + length);
                return;
            }
        }
        linear.position(linear.position() + length);
    }
}
