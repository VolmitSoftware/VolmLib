package art.arcane.volmlib.util.data;

import art.arcane.volmlib.util.io.CountingDataInputStream;

import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

public final class Varint {
    public static final int MAX_LONG_BYTES = 10;
    private static final long MORE = 0x8080808080808080L;
    private static final VarHandle EIGHT_BYTES = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private Varint() {
    }

    public static void writeSignedVarLong(long value, DataOutput out) throws IOException {
        writeUnsignedVarLong((value << 1) ^ (value >> 63), out);
    }

    public static void writeUnsignedVarLong(long value, DataOutput out) throws IOException {
        while ((value & 0xFFFFFFFFFFFFFF80L) != 0L) {
            out.writeByte(((int) value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte((int) value & 0x7F);
    }

    /**
     * Encodes {@code value} into {@code buffer} at {@code offset} (up to 10 bytes) and returns the offset after it;
     * the bytes are the ones {@link #writeUnsignedVarLong(long, DataOutput)} emits.
     */
    public static int writeUnsignedVarLong(long value, byte[] buffer, int offset) {
        while ((value & 0xFFFFFFFFFFFFFF80L) != 0L) {
            buffer[offset++] = (byte) (((int) value & 0x7F) | 0x80);
            value >>>= 7;
        }
        buffer[offset++] = (byte) ((int) value & 0x7F);
        return offset;
    }

    /** The word whose bits lie seven to a byte in eight bytes. */
    private static long join(long bytes) {
        long quarters = (bytes & 0x7F007F007F007F00L) >>> 1 | bytes & 0x007F007F007F007FL;
        long halves = (quarters & 0x3FFF00003FFF0000L) >>> 2 | quarters & 0x00003FFF00003FFFL;
        return (halves & 0x0FFFFFFF00000000L) >>> 4 | halves & 0x000000000FFFFFFFL;
    }

    public static void writeSignedVarInt(int value, DataOutput out) throws IOException {
        writeUnsignedVarInt((value << 1) ^ (value >> 31), out);
    }

    public static void writeUnsignedVarInt(int value, DataOutput out) throws IOException {
        while ((value & 0xFFFFFF80) != 0L) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value & 0x7F);
    }

    public static byte[] writeSignedVarInt(int value) {
        return writeUnsignedVarInt((value << 1) ^ (value >> 31));
    }

    public static byte[] writeUnsignedVarInt(int value) {
        byte[] byteArrayList = new byte[10];
        int i = 0;
        while ((value & 0xFFFFFF80) != 0L) {
            byteArrayList[i++] = ((byte) ((value & 0x7F) | 0x80));
            value >>>= 7;
        }
        byteArrayList[i] = ((byte) (value & 0x7F));
        byte[] out = new byte[i + 1];
        for (; i >= 0; i--) {
            out[i] = byteArrayList[i];
        }
        return out;
    }

    public static long readSignedVarLong(DataInput in) throws IOException {
        long raw = readUnsignedVarLong(in);
        long temp = (((raw << 63) >> 63) ^ raw) >> 1;
        return temp ^ (raw & (1L << 63));
    }

    public static long readUnsignedVarLong(DataInput in) throws IOException {
        long value = 0L;
        int i = 0;
        long b;
        while (((b = in.readByte()) & 0x80L) != 0) {
            value |= (b & 0x7F) << i;
            i += 7;
            if (i > 63) {
                throw new IllegalArgumentException("Variable length quantity is too long");
            }
        }
        return value | (b << i);
    }

    /** Reads the next {@code count} words, each as {@link #readUnsignedVarLong(DataInput)} does. */
    public static void readUnsignedVarLongs(DataInputStream in, long[] words, int count) throws IOException {
        if (in instanceof CountingDataInputStream counted) {
            counted.readUnsignedVarLongs(words, count);
            return;
        }
        for (int index = 0; index < count; index++) {
            words[index] = readUnsignedVarLong(in);
        }
    }

    /**
     * Decodes words {@code from} to {@code to} out of a buffer that holds {@link #MAX_LONG_BYTES} for each of them.
     *
     * @return the offset after the last one
     */
    public static int readUnsignedVarLongs(byte[] buffer, int offset, long[] words, int from, int to) {
        int position = offset;
        for (int index = from; index < to; index++) {
            long eight = (long) EIGHT_BYTES.get(buffer, position);
            long ends = ~eight & MORE;
            if (ends != 0L) {
                int bits = Long.numberOfTrailingZeros(ends) + 1;
                words[index] = join(eight & -1L >>> (Long.SIZE - bits));
                position += bits / Byte.SIZE;
                continue;
            }
            byte ninth = buffer[position + 8];
            long word = join(eight) | (ninth & 0x7FL) << 56;
            position += 9;
            if (ninth < 0) {
                byte tenth = buffer[position++];
                if (tenth < 0) {
                    throw new IllegalArgumentException("Variable length quantity is too long");
                }
                word |= (long) tenth << 63;
            }
            words[index] = word;
        }
        return position;
    }

    public static int readSignedVarInt(DataInput in) throws IOException {
        int raw = readUnsignedVarInt(in);
        int temp = (((raw << 31) >> 31) ^ raw) >> 1;
        return temp ^ (raw & (1 << 31));
    }

    public static int readUnsignedVarInt(DataInput in) throws IOException {
        int value = 0;
        int i = 0;
        int b;
        while (((b = in.readByte()) & 0x80) != 0) {
            value |= (b & 0x7F) << i;
            i += 7;
            if (i > 35) {
                throw new IllegalArgumentException("Variable length quantity is too long");
            }
        }
        return value | (b << i);
    }

    public static int readSignedVarInt(byte[] bytes) {
        int raw = readUnsignedVarInt(bytes);
        int temp = (((raw << 31) >> 31) ^ raw) >> 1;
        return temp ^ (raw & (1 << 31));
    }

    public static int readUnsignedVarInt(byte[] bytes) {
        int value = 0;
        int i = 0;
        byte rb = Byte.MIN_VALUE;
        for (byte b : bytes) {
            rb = b;
            if ((b & 0x80) == 0) {
                break;
            }
            value |= (b & 0x7f) << i;
            i += 7;
            if (i > 35) {
                throw new IllegalArgumentException("Variable length quantity is too long");
            }
        }
        return value | (rb << i);
    }
}
