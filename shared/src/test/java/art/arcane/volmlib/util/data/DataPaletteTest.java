package art.arcane.volmlib.util.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DataPaletteTest {
    @Test
    public void valuesKeepTheOrderTheyWereFirstSeenIn() {
        DataPalette<String> palette = new DataPalette<>();
        List<String> seen = new ArrayList<>();
        for (int round = 0; round < 3; round++) {
            for (int value = 0; value < 300; value++) {
                String text = value == 40 ? null : "value " + value * 7 % 300;
                if (!seen.contains(text)) {
                    seen.add(text);
                }
                assertEquals(seen.indexOf(text), palette.getIndex(text));
            }
        }
        assertEquals(seen, palette.getPalette());
    }

    @Test
    public void aPaletteThatWasReadKeepsItsIndexes() {
        List<String> read = new ArrayList<>();
        for (int value = 0; value < 100; value++) {
            read.add("value " + value % 90);
        }
        DataPalette<String> palette = new DataPalette<>(read);
        assertEquals(5, palette.getIndex("value 5"));
        assertEquals(89, palette.getIndex("value 89"));
        assertEquals(100, palette.getIndex("new"));
        assertEquals("new", palette.get(100));
    }

    @Test
    public void aLargePaletteIsNotSearchedFromTheStart() {
        AtomicLong comparisons = new AtomicLong();
        DataPalette<Counted> palette = new DataPalette<>();
        for (int round = 0; round < 2; round++) {
            for (int value = 0; value < 4096; value++) {
                assertEquals(value, palette.getIndex(new Counted(value, comparisons)));
            }
        }
        assertTrue(comparisons.get() + " comparisons", comparisons.get() < 8192 * 4);
    }

    private record Counted(int value, AtomicLong comparisons) {
        @Override
        public boolean equals(Object other) {
            comparisons.incrementAndGet();
            return other instanceof Counted counted && counted.value == value;
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(new int[]{value});
        }
    }
}
