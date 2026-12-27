/*
 * Iris is a World Generator for Minecraft Bukkit Servers
 * Copyright (c) 2022 Arcane Arts (Volmit Software)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package art.arcane.volmlib.util.hunk.bits;

import art.arcane.volmlib.util.data.Varint;
import org.apache.commons.lang3.Validate;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;

public class DataContainer<T> {
    private static final boolean TRIM = Boolean.getBoolean("iris.trim-palette");
    private static final int PRESENT = -1;
    private static final long[] ALIGNED_FIRST_WORD_MASK = alignedFirstWordMasks();
    protected static final int INITIAL_BITS = 3;
    private static final long LOWEST_BIT_OF_EACH_ID = 0x1249249249249249L;
    protected static final int LINEAR_BITS_LIMIT = 4;
    protected static final int LINEAR_INITIAL_LENGTH = (int) Math.pow(2, LINEAR_BITS_LIMIT) + 2;
    protected static final int[] BIT = computeBitLimits();
    private final Lock read, write;

    private volatile Palette<T> palette;
    private volatile DataBits data;
    private volatile int version;
    private final int length;
    private final Writable<T> writer;

    public DataContainer(Writable<T> writer, int length) {
        ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        this.read = lock.readLock();
        this.write = lock.writeLock();

        this.writer = writer;
        this.length = length;
        this.data = new DataBits(length == 4096 ? memoryBits(1) : INITIAL_BITS, length == 4096 ? 64 : length);
        this.palette = newPalette(INITIAL_BITS);
    }

    public DataContainer(DataInputStream din, Writable<T> writer) throws IOException {
        ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        this.read = lock.readLock();
        this.write = lock.writeLock();

        this.writer = writer;
        this.length = Varint.readUnsignedVarInt(din);
        this.palette = newPalette(din);
        this.data = readData(din);

        // writeDos() always trims before serializing, so anything we read back is already minimal.
        // Re-scanning every entry on load is pure overhead; -Diris.trim-palette=true restores it.
        if (TRIM) {
            trim();
        }
    }

    private static long[] alignedFirstWordMasks() {
        long[] masks = new long[16];
        for (int bits = 1; bits < masks.length; bits++) {
            long valueMask = (1L << bits) - 1L;
            for (int position = 0; position < 64 / bits; position++) {
                if ((position & 0x333) == 0) {
                    masks[bits] |= valueMask << (position * bits);
                }
            }
        }
        return masks;
    }

    private DataBits readData(DataInputStream input) throws IOException {
        int wireBits = palette.bits();
        if (length != 4096) {
            return new DataBits(wireBits, length, input);
        }
        int count = DataBits.dataLength(wireBits, length);
        long[] words = DataBits.readWords(input, count);
        DataBits compact = (words[0] & ~ALIGNED_FIRST_WORD_MASK[wireBits]) == 0L ? compactData(words, wireBits) : null;
        return compact == null ? new DataBits(wireBits, length, DataBits.copyOf(words, count)) : compact;
    }

    /** The aligned entries on their own, or null when another position holds a value. */
    private DataBits compactData(long[] words, int wireBits) {
        int bits = memoryBits(palette.size() + 1);
        DataBits loaded = new DataBits(bits, 64);
        int valuesPerLong = 64 / wireBits;
        long wireMask = (1L << wireBits) - 1L;
        int memoryMask = (1 << bits) - 1;
        for (int position = 0; position < length; position += valuesPerLong) {
            long packed = words[position / valuesPerLong];
            if (packed == 0L) {
                continue;
            }
            int count = Math.min(valuesPerLong, length - position);
            for (int offset = 0; offset < count; offset++) {
                int id = (int) ((packed >>> (offset * wireBits)) & wireMask);
                if (id == 0) {
                    continue;
                }
                int index = position + offset;
                if ((index & 0x333) != 0) {
                    return null;
                }
                if (id > memoryMask) {
                    Validate.inclusiveBetween(0L, memoryMask, id);
                }
                setUnpublished(loaded, compactPosition(index), id);
            }
        }
        return loaded;
    }

    private static void setUnpublished(DataBits bits, int position, int id) {
        int valuesPerLong = 64 / bits.getBits();
        int word = position / valuesPerLong;
        int shift = (position % valuesPerLong) * bits.getBits();
        bits.getRaw().setPlain(word, bits.getRaw().getPlain(word) | ((long) id << shift));
    }

    private static int compactPosition(int position) {
        return ((position & 0xc) >>> 2) | ((position & 0xc0) >>> 4) | ((position & 0xc00) >>> 6);
    }

    private static int expandedPosition(int position) {
        return ((position & 3) << 2) | ((position & 12) << 4) | ((position & 48) << 6);
    }

    private int logicalId(DataBits bits, int position) {
        if (bits.getSize() == length) {
            return bits.getUnchecked(position);
        }
        return (position & 0x333) == 0 ? bits.getUnchecked(compactPosition(position)) : 0;
    }

    private DataBits expandedData(DataBits compact, int bits) {
        DataBits expanded = new DataBits(bits, length);
        for (int position = 0; position < compact.getSize(); position++) {
            setUnpublished(expanded, expandedPosition(position), compact.getUnchecked(position));
        }
        return expanded;
    }

    private static int[] computeBitLimits() {
        int[] m = new int[16];

        for (int i = 0; i < m.length; i++) {
            m[i] = (int) Math.pow(2, i);
        }

        return m;
    }

    protected static int bits(int size) {
        if (DataContainer.BIT[INITIAL_BITS] >= size) {
            return INITIAL_BITS;
        }

        for (int i = 0; i < DataContainer.BIT.length; i++) {
            if (DataContainer.BIT[i] >= size) {
                return i;
            }
        }

        return DataContainer.BIT.length - 1;
    }

    private static int memoryBits(int size) {
        if (size <= 2) {
            return 1;
        }
        if (size <= 4) {
            return 2;
        }
        return bits(size);
    }

    public String toString() {
        return "DataContainer <" + length + " x " + data.getBits() + " bits> -> Palette<" + palette.getClass().getSimpleName().replaceAll("\\QPalette\\E", "") + ">: " + palette.size() +
                " " + data.toString() + " PalBit: " + palette.bits();
    }

    public byte[] write() throws IOException {
        ByteArrayOutputStream boas = new ByteArrayOutputStream();
        write(boas);
        return boas.toByteArray();
    }

    public void write(OutputStream out) throws IOException {
        writeDos(new DataOutputStream(out));
    }

    public void writeDos(DataOutputStream dos) throws IOException {
        write.lock();
        version++;
        try {
            trim();
            Varint.writeUnsignedVarInt(length, dos);
            Varint.writeUnsignedVarInt(palette.size(), dos);
            palette.iterateIO((data, __) -> writer.writeNodeData(dos, data));
            writeData(dos);
            dos.flush();
        } finally {
            version++;
            write.unlock();
        }
    }

    private void writeData(DataOutputStream dos) throws IOException {
        int wireBits = palette.bits();
        if (data.getSize() == length && data.getBits() == wireBits) {
            data.write(dos);
            return;
        }
        int valuesPerLong = 64 / wireBits;
        int wordCount = (length + valuesPerLong - 1) / valuesPerLong;
        byte[] buffer = DataBits.scratch(wordCount * Varint.MAX_LONG_BYTES);
        int written = 0;
        if (data.getSize() != length) {
            int word = 0;
            long packed = 0L;
            for (int position = 0; position < data.getSize(); position++) {
                int id = data.getUnchecked(position);
                if (id == 0) {
                    continue;
                }
                int index = expandedPosition(position);
                int targetWord = index / valuesPerLong;
                while (word < targetWord) {
                    written = Varint.writeUnsignedVarLong(packed, buffer, written);
                    packed = 0L;
                    word++;
                }
                packed |= (long) id << ((index % valuesPerLong) * wireBits);
            }
            while (word < wordCount) {
                written = Varint.writeUnsignedVarLong(packed, buffer, written);
                packed = 0L;
                word++;
            }
            dos.write(buffer, 0, written);
            return;
        }
        int position = 0;
        while (position < length) {
            long packed = 0L;
            for (int valueIndex = 0; valueIndex < valuesPerLong && position < length; valueIndex++) {
                packed |= (long) logicalId(data, position++) << (valueIndex * wireBits);
            }
            written = Varint.writeUnsignedVarLong(packed, buffer, written);
        }
        dos.write(buffer, 0, written);
    }

    private Palette<T> newPalette(DataInputStream din) throws IOException {
        int paletteSize = Varint.readUnsignedVarInt(din);
        Palette<T> d = newPalette(bits(paletteSize + 1));
        d.from(paletteSize, writer, din);
        return d;
    }

    private Palette<T> newPalette(int bits) {
        if (bits <= LINEAR_BITS_LIMIT) {
            return new LinearPalette<>(LINEAR_INITIAL_LENGTH);
        }

        return new HashPalette<>();
    }

    public void set(int position, T t) {
        Validate.inclusiveBetween(0L, (length - 1L), position);
        if (trySetOptimistic(position, t)) {
            return;
        }

        write.lock();
        version++;
        try {
            if (data.getSize() != length && (position & 0x333) != 0) {
                data = expandedData(data, palette.bits());
            }
            int id = palette.id(t);
            if (id < 0) {
                id = palette.add(t);
            }
            updateBits();
            data.set(data.getSize() != length ? compactPosition(position) : position, id);
        } finally {
            version++;
            write.unlock();
        }
    }

    private boolean trySetOptimistic(int position, T t) {
        int stamp = version;
        if ((stamp & 1) != 0) {
            return false;
        }
        DataBits localData = data;
        boolean compact = localData.getSize() != length;
        if (compact && (position & 0x333) != 0) {
            return t == null && version == stamp;
        }
        int id = palette.id(t);
        if (id < 0 || version != stamp) {
            return false;
        }
        localData.set(compact ? compactPosition(position) : position, id);
        return version == stamp;
    }

    @SuppressWarnings("NonAtomicOperationOnVolatileField")
    private void updateBits() {
        int bits = data.getSize() != length ? memoryBits(palette.size() + 1) : palette.bits();
        if (bits == data.getBits())
            return;

        if (data.getBits() <= LINEAR_BITS_LIMIT != bits <= LINEAR_BITS_LIMIT) {
            palette = newPalette(bits).from(palette);
        }

        data = data.setBits(bits);
    }

    public void copyTo(int[] positions, T[] destination) {
        if (destination.length != positions.length) {
            throw new IllegalArgumentException("Position and destination lengths must match");
        }
        for (int position : positions) {
            Validate.inclusiveBetween(0L, length - 1L, position);
        }
        read.lock();
        try {
            DataBits localData = data;
            for (int index = 0; index < positions.length; index++) {
                int id = logicalId(localData, positions[index]);
                destination[index] = id <= 0 ? null : palette.get(id);
            }
        } finally {
            read.unlock();
        }
    }

    /**
     * Writes the palette id of every present position into {@code destination} and leaves absent positions
     * untouched, with one read per packed word and empty words skipped.
     *
     * @return the value of each id, null for the absent id 0; or null, with nothing written, when the ids do not fit a byte
     */
    public Object[] copyPresentIds(byte[] destination) {
        if (destination.length < length) {
            throw new IllegalArgumentException("Destination holds " + destination.length + " of " + length + " positions");
        }
        read.lock();
        try {
            DataBits localData = data;
            Palette<T> localPalette = palette;
            if (localPalette.size() > 0xFF) {
                return null;
            }
            Object[] values = new Object[localPalette.size() + 1];
            for (int id = 1; id < values.length; id++) {
                values[id] = localPalette.get(id);
            }
            int bits = localData.getBits();
            int valuesPerLong = 64 / bits;
            long mask = (1L << bits) - 1L;
            int size = localData.getSize();
            boolean compact = size != length;
            AtomicLongArray words = localData.getRaw();
            for (int word = 0; word < words.length(); word++) {
                long packed = words.get(word);
                int position = word * valuesPerLong;
                int end = Math.min(position + valuesPerLong, size);
                while (packed != 0L && position < end) {
                    int id = (int) (packed & mask);
                    if (id > 0 && id < values.length) {
                        destination[compact ? expandedPosition(position) : position] = (byte) id;
                    }
                    packed >>>= bits;
                    position++;
                }
            }
            return values;
        } finally {
            read.unlock();
        }
    }

    /**
     * Marks every present position whose value {@code wanted} accepts in {@code marks}, 64 positions to a long from its
     * lowest bit up. Marks that are already there stay.
     */
    public void mark(Predicate<? super T> wanted, long[] marks) {
        requireMarks(marks);
        read.lock();
        try {
            if (data.getBits() == INITIAL_BITS && data.getSize() == length) {
                markWords(wanted, marks);
            } else {
                iteratePresent((position, value) -> {
                    if (wanted.test(value)) {
                        marks[position / Long.SIZE] |= 1L << position;
                    }
                });
            }
        } finally {
            read.unlock();
        }
    }

    /** {@link #mark} for ids of {@link #INITIAL_BITS} bits, all the values of a word at once. */
    private void markWords(Predicate<? super T> wanted, long[] marks) {
        DataBits localData = data;
        Palette<T> localPalette = palette;
        long[] ids = new long[localPalette.size()];
        int wantedIds = 0;
        for (int id = 1; id <= localPalette.size(); id++) {
            if (wanted.test(localPalette.get(id))) {
                ids[wantedIds++] = id * LOWEST_BIT_OF_EACH_ID;
            }
        }
        int valuesPerLong = localData.valuesPerLong();
        for (int word = 0; word < localData.wordCount(); word++) {
            long packed = localData.word(word);
            if (packed == 0L) {
                continue;
            }
            long other = LOWEST_BIT_OF_EACH_ID;
            for (int id = 0; id < wantedIds; id++) {
                long differs = packed ^ ids[id];
                other &= differs | (differs >>> 1) | (differs >>> 2);
            }
            int first = word * valuesPerLong;
            int count = Math.min(valuesPerLong, length - first);
            long marked = everyThirdBit(~other) & ((1L << count) - 1L);
            int into = first % Long.SIZE;
            marks[first / Long.SIZE] |= marked << into;
            if (into + count > Long.SIZE) {
                marks[(first / Long.SIZE) + 1] |= marked >>> (Long.SIZE - into);
            }
        }
    }

    /** Gives every marked position this value, with the marks laid out as those of {@link #mark}. */
    public void setMarked(long[] marks, T value) {
        requireMarks(marks);
        write.lock();
        version++;
        try {
            if (data.getSize() != length) {
                data = expandedData(data, palette.bits());
            }
            int id = palette.id(value);
            if (id < 0) {
                id = palette.add(value);
            }
            updateBits();
            int bits = data.getBits();
            int valuesPerLong = data.valuesPerLong();
            long valueMask = (1L << bits) - 1L;
            AtomicLongArray words = data.getRaw();
            for (int word = 0; word < words.length(); word++) {
                int first = word * valuesPerLong;
                int count = Math.min(valuesPerLong, length - first);
                int from = first % Long.SIZE;
                long marked = marks[first / Long.SIZE] >>> from;
                if (from + count > Long.SIZE) {
                    marked |= marks[(first / Long.SIZE) + 1] << (Long.SIZE - from);
                }
                marked &= (1L << count) - 1L;
                if (marked != 0L) {
                    long places = bits == INITIAL_BITS ? toEveryThirdBit(marked) : spread(marked, bits);
                    words.set(word, (words.get(word) & ~(places * valueMask)) | (places * id));
                }
            }
        } finally {
            version++;
            write.unlock();
        }
    }

    private void requireMarks(long[] marks) {
        if (marks.length < (length + Long.SIZE - 1) / Long.SIZE) {
            throw new IllegalArgumentException("Marks hold " + (marks.length * Long.SIZE) + " of " + length + " positions");
        }
    }

    private static long spread(long bits, int distance) {
        long spread = 0L;
        for (long left = bits; left != 0L; left &= left - 1L) {
            spread |= 1L << (Long.numberOfTrailingZeros(left) * distance);
        }
        return spread;
    }

    /** The other way round from {@link #everyThirdBit}. */
    private static long toEveryThirdBit(long bits) {
        long spread = bits & 0x1FFFFFL;
        spread = (spread | (spread << 32)) & 0x001F00000000FFFFL;
        spread = (spread | (spread << 16)) & 0x001F0000FF0000FFL;
        spread = (spread | (spread << 8)) & 0x100F00F00F00F00FL;
        spread = (spread | (spread << 4)) & 0x10C30C30C30C30C3L;
        return (spread | (spread << 2)) & LOWEST_BIT_OF_EACH_ID;
    }

    /** Bits 0, 3, 6 and so on up to 60, moved next to each other. */
    private static long everyThirdBit(long bits) {
        long packed = bits & LOWEST_BIT_OF_EACH_ID;
        packed = (packed | (packed >>> 2)) & 0x10C30C30C30C30C3L;
        packed = (packed | (packed >>> 4)) & 0x100F00F00F00F00FL;
        packed = (packed | (packed >>> 8)) & 0x001F0000FF0000FFL;
        packed = (packed | (packed >>> 16)) & 0x001F00000000FFFFL;
        return (packed | (packed >>> 32)) & 0x1FFFFFL;
    }

    public T get(int position) {
        Validate.inclusiveBetween(0L, (length - 1L), position);
        int stamp = version;
        if ((stamp & 1) == 0) {
            DataBits localData = data;
            Palette<T> localPalette = palette;
            int id = logicalId(localData, position);
            if (version == stamp) {
                return id <= 0 ? null : localPalette.get(id);
            }
        }
        read.lock();
        try {
            DataBits localData = data;
            int id = logicalId(localData, position);
            return id <= 0 ? null : palette.get(id);
        } finally {
            read.unlock();
        }
    }

    /** False when no position holds such a value. A value that was overwritten may still count. */
    public boolean mayHold(Predicate<T> wanted) {
        Palette<T> localPalette = palette;
        for (int id = 1; id <= localPalette.size(); id++) {
            T value = localPalette.get(id);
            if (value != null && wanted.test(value)) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when no position holds a value. Short-circuits on the first present entry, so it
     * costs at most one full bit-scan — the same class of work writeDos' trim already does.
     */
    public boolean isEmptyData() {
        read.lock();
        try {
            return data.isZero();
        } finally {
            read.unlock();
        }
    }

    public void iteratePresent(IndexedConsumer<T> consumer) {
        read.lock();
        try {
            DataBits localData = data;
            Palette<T> localPalette = palette;
            boolean compact = localData.getSize() != length;
            int bits = localData.getBits();
            int valuesPerLong = localData.valuesPerLong();
            long mask = (1L << bits) - 1L;
            int size = localData.getSize();
            int words = localData.wordCount();
            for (int word = 0; word < words; word++) {
                long packed = localData.word(word);
                int position = word * valuesPerLong;
                int end = Math.min(position + valuesPerLong, size);
                while (packed != 0L && position < end) {
                    int id = (int) (packed & mask);
                    if (id > 0) {
                        consumer.accept(compact ? expandedPosition(position) : position, localPalette.get(id));
                    }
                    packed >>>= bits;
                    position++;
                }
            }
        } finally {
            read.unlock();
        }
    }

    public void iteratePresentIO(IndexedIOConsumer<T> consumer) throws IOException {
        read.lock();
        try {
            DataBits localData = data;
            Palette<T> localPalette = palette;
            boolean compact = localData.getSize() != length;
            int bits = localData.getBits();
            int valuesPerLong = localData.valuesPerLong();
            long mask = (1L << bits) - 1L;
            int size = localData.getSize();
            int words = localData.wordCount();
            for (int word = 0; word < words; word++) {
                long packed = localData.word(word);
                int position = word * valuesPerLong;
                int end = Math.min(position + valuesPerLong, size);
                while (packed != 0L && position < end) {
                    int id = (int) (packed & mask);
                    if (id > 0) {
                        consumer.accept(compact ? expandedPosition(position) : position, localPalette.get(id));
                    }
                    packed >>>= bits;
                    position++;
                }
            }
        } finally {
            read.unlock();
        }
    }

    public int size() {
        return length;
    }

    /**
     * Renumbers the palette down to the ids actually referenced by the data.
     * <p>
     * Byte-identical to the previous Int2IntRBTreeMap implementation: old ids are visited in
     * ascending order (the tree map iterated its keys sorted), so {@link Palette#add(Object)}
     * hands out exactly the same new ids, and absent/zero ids still map to 0.
     */
    private void trim() {
        DataBits localData = data;
        int paletteSize = palette.size();
        int size = localData.getSize();
        int bits = localData.getBits();
        int valuesPerLong = localData.valuesPerLong();
        int words = localData.wordCount();
        long mask = (1L << bits) - 1L;
        long present = 0L;
        int scanned = 0;
        if (paletteSize <= 63) {
            long allPresent = (1L << paletteSize) - 1L;
            if (allPresent == 0L) {
                return;
            }
            scan:
            for (int word = 0; scanned < size; word++) {
                long packed = localData.word(word);
                int count = Math.min(valuesPerLong, size - scanned);
                if (packed == 0L) {
                    scanned += count;
                    continue;
                }
                for (int value = 0; value < count; value++, scanned++) {
                    int id = (int) (packed & mask);
                    packed >>>= bits;
                    if (id > 63) {
                        break scan;
                    }
                    if (id > 0) {
                        present |= 1L << (id - 1);
                        if (present == allPresent) {
                            return;
                        }
                    }
                }
            }
        }
        int maxId = Long.SIZE - Long.numberOfLeadingZeros(present);
        int[] remap = new int[Math.max(Math.max(paletteSize, maxId) + 1, 16)];
        int distinct = Long.bitCount(present);
        for (int id = 1; id <= maxId; id++) {
            if ((present & (1L << (id - 1))) != 0L) {
                remap[id] = PRESENT;
            }
        }

        int word = scanned / valuesPerLong;
        int offset = scanned - word * valuesPerLong;
        long packed = scanned < size ? localData.word(word) >>> (offset * bits) : 0L;
        for (int i = scanned; i < size; i++) {
            int x = (int) (packed & mask);
            if (++offset == valuesPerLong) {
                offset = 0;
                word++;
                packed = word < words ? localData.word(word) : 0L;
            } else {
                packed >>>= bits;
            }
            if (x <= 0) continue;
            if (x >= remap.length) {
                remap = Arrays.copyOf(remap, Math.max(x + 1, remap.length << 1));
            }
            if (remap[x] == 0) {
                remap[x] = PRESENT;
                distinct++;
                if (x > maxId) {
                    maxId = x;
                }
                if (distinct == paletteSize) {
                    return;
                }
            }
        }

        if (distinct == paletteSize)
            return;

        int trimmedBits = size != length ? memoryBits(distinct + 1) : bits(distinct + 1);
        Palette<T> trimmed = newPalette(trimmedBits);
        for (int id = 1; id <= maxId; id++) {
            if (remap[id] != 0) {
                remap[id] = trimmed.add(palette.get(id));
            }
        }

        DataBits tBits = new DataBits(trimmedBits, size);
        int targetPerLong = tBits.valuesPerLong();
        int targetWord = 0;
        int targetOffset = 0;
        long target = 0L;
        word = 0;
        offset = 0;
        packed = words > 0 ? localData.word(0) : 0L;
        for (int i = 0; i < size; i++) {
            int x = (int) (packed & mask);
            if (++offset == valuesPerLong) {
                offset = 0;
                word++;
                packed = word < words ? localData.word(word) : 0L;
            } else {
                packed >>>= bits;
            }
            target |= (long) (x <= 0 ? 0 : remap[x]) << (targetOffset * trimmedBits);
            if (++targetOffset == targetPerLong) {
                tBits.getRaw().setPlain(targetWord++, target);
                target = 0L;
                targetOffset = 0;
            }
        }
        if (targetOffset > 0) {
            tBits.getRaw().setPlain(targetWord, target);
        }

        data = tBits;
        palette = trimmed;
    }

    @FunctionalInterface
    public interface IndexedConsumer<T> {
        void accept(int position, T value);
    }

    @FunctionalInterface
    public interface IndexedIOConsumer<T> {
        void accept(int position, T value) throws IOException;
    }
}
