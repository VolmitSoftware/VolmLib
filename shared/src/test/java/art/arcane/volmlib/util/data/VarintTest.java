package art.arcane.volmlib.util.data;

import art.arcane.volmlib.util.io.CountingDataInputStream;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class VarintTest {
    @Test
    public void manyWordsAreReadLikeOneAfterTheOther() throws IOException {
        for (long seed = 1L; seed <= 20L; seed++) {
            long[] words = words(1 + new Random(seed).nextInt(30_000), seed);
            byte[] bytes = stream(words);
            for (InputStream source : List.of(new ByteArrayInputStream(bytes), new ShortReads(bytes, seed))) {
                CountingDataInputStream input = CountingDataInputStream.readAhead(source);
                assertWords(words, input);
                assertEquals(bytes.length, input.count());
                assertEquals(-1, input.read());
            }
            CountingDataInputStream wrapped = CountingDataInputStream.wrap(new ByteArrayInputStream(bytes));
            assertWords(words, wrapped);
            assertEquals(bytes.length, wrapped.count());
            assertWords(words, new DataInputStream(new ByteArrayInputStream(bytes)));
        }
    }

    @Test
    public void wordsThatAreCutOrTooLongAreRefused() throws IOException {
        long[] words = words(3_000, 7L);
        byte[] bytes = stream(words);
        for (int cut : new int[]{0, 1, bytes.length / 2, bytes.length - 1}) {
            CountingDataInputStream input = CountingDataInputStream.readAhead(new ByteArrayInputStream(bytes, 0, cut));
            assertThrows(EOFException.class, () -> Varint.readUnsignedVarLongs(input, new long[words.length], words.length));
        }
        byte[] endless = new byte[64];
        Arrays.fill(endless, (byte) 0x81);
        assertThrows(IllegalArgumentException.class, () -> Varint.readUnsignedVarLongs(
                CountingDataInputStream.readAhead(new ByteArrayInputStream(endless)), new long[2], 2));
        assertThrows(IllegalArgumentException.class, () -> Varint.readUnsignedVarLongs(
                new DataInputStream(new ByteArrayInputStream(endless)), new long[2], 2));
    }

    @Test
    public void aMarkStillCoversWordsReadTogether() throws IOException {
        long[] words = words(20_000, 3L);
        CountingDataInputStream input = CountingDataInputStream.readAhead(new ByteArrayInputStream(stream(words)));
        input.mark(Integer.MAX_VALUE);
        assertWords(words, input);
        input.reset();
        assertEquals(0L, input.count());
        assertWords(words, input);
    }

    private static void assertWords(long[] expected, DataInputStream input) throws IOException {
        long[] actual = new long[expected.length + 3];
        int split = expected.length / 3;
        long[] head = new long[split];
        Varint.readUnsignedVarLongs(input, head, split);
        Varint.readUnsignedVarLongs(input, actual, expected.length - split);
        System.arraycopy(actual, 0, actual, split, expected.length - split);
        System.arraycopy(head, 0, actual, 0, split);
        assertArrayEquals(expected, Arrays.copyOf(actual, expected.length));
    }

    private static long[] words(int count, long seed) {
        Random random = new Random(seed);
        long[] words = new long[count];
        for (int index = 0; index < count; index++) {
            int bits = index <= 128 ? index >> 1 : random.nextInt(65);
            long word = bits == 0 ? 0L : random.nextLong() >>> (64 - bits);
            words[index] = bits > 0 && (index & 1) == 0 ? word | (1L << (bits - 1)) : word;
        }
        return words;
    }

    private static byte[] stream(long[] words) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);
        for (long word : words) {
            Varint.writeUnsignedVarLong(word, output);
        }
        return bytes.toByteArray();
    }

    private static final class ShortReads extends ByteArrayInputStream {
        private final Random random;

        private ShortReads(byte[] bytes, long seed) {
            super(bytes);
            random = new Random(seed);
        }

        @Override
        public synchronized int read(byte[] target, int offset, int length) {
            return super.read(target, offset, length == 0 ? 0 : 1 + random.nextInt(Math.min(length, 700)));
        }
    }
}
