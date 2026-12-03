package art.arcane.volmlib.util.noise;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RegionBoundedTableTest {
    private static final long MIB = 1L << 20;
    private static final long HEADER = 16L;
    private static final int LONGS_PER_SLOT = 4;
    private static final int MAX_SLOTS = 1 << 16;

    @Test
    public void twoMebibyteRegionsKeepTableUnderHalfARegion() {
        assertEquals(1 << 14, RegionBoundedTable.slots(2L * MIB, HEADER, LONGS_PER_SLOT, MAX_SLOTS));
    }

    @Test
    public void largerRegionsGrowUntilTheCap() {
        assertEquals(1 << 15, RegionBoundedTable.slots(4L * MIB, HEADER, LONGS_PER_SLOT, MAX_SLOTS));
        assertEquals(1 << 16, RegionBoundedTable.slots(8L * MIB, HEADER, LONGS_PER_SLOT, MAX_SLOTS));
        assertEquals(1 << 16, RegionBoundedTable.slots(32L * MIB, HEADER, LONGS_PER_SLOT, MAX_SLOTS));
    }

    @Test
    public void headerIsCountedAgainstTheBound() {
        long region = 2L * MIB;
        assertEquals(1 << 15, RegionBoundedTable.slots(region, 0L, LONGS_PER_SLOT, MAX_SLOTS));
        assertEquals(1 << 14, RegionBoundedTable.slots(region, 1L, LONGS_PER_SLOT, MAX_SLOTS));
    }

    @Test
    public void everyRegionSizeYieldsANonHumongousPowerOfTwo() {
        for (long region = MIB; region <= 512L * MIB; region <<= 1) {
            for (long header = 12L; header <= 24L; header += 4L) {
                int slots = RegionBoundedTable.slots(region, header, LONGS_PER_SLOT, MAX_SLOTS);
                long bytes = header + (long) slots * LONGS_PER_SLOT * Long.BYTES;
                assertEquals(1, Integer.bitCount(slots));
                assertTrue(slots <= MAX_SLOTS);
                assertTrue(bytes <= region / 2L);
                assertTrue(slots == MAX_SLOTS || header + 2L * slots * LONGS_PER_SLOT * Long.BYTES > region / 2L);
            }
        }
    }

    @Test
    public void runningJvmTableIsAPowerOfTwoWithinTheCap() {
        int slots = RegionBoundedTable.slots(LONGS_PER_SLOT, MAX_SLOTS);
        assertEquals(1, Integer.bitCount(slots));
        assertTrue(slots <= MAX_SLOTS);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonPowerOfTwoCap() {
        RegionBoundedTable.slots(2L * MIB, HEADER, LONGS_PER_SLOT, 3);
    }
}
