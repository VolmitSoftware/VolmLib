package art.arcane.volmlib.util.noise;

import com.sun.management.HotSpotDiagnosticMXBean;

import java.lang.management.ManagementFactory;

/**
 * Sizes power-of-two slot tables so their backing long[] stays a regular G1 allocation. G1 allocates any object
 * larger than half a heap region as humongous: it takes whole regions of its own, and the tail of the last one is
 * wasted. The bound therefore counts the array header as well as the payload.
 */
final class RegionBoundedTable {
    private RegionBoundedTable() {
    }

    static int slots(int longsPerSlot, int maxSlots) {
        long regionBytes = g1RegionBytes();
        long headerBytes = longArrayHeaderBytes();
        if (regionBytes <= 0L || headerBytes < 0L) {
            return maxSlots;
        }
        return slots(regionBytes, headerBytes, longsPerSlot, maxSlots);
    }

    static int slots(long regionBytes, long headerBytes, int longsPerSlot, int maxSlots) {
        if (Integer.bitCount(maxSlots) != 1 || longsPerSlot <= 0) {
            throw new IllegalArgumentException("maxSlots must be a power of two and longsPerSlot positive");
        }
        long slotBytes = (long) longsPerSlot * Long.BYTES;
        long fitting = (regionBytes / 2L - headerBytes) / slotBytes;
        if (fitting < 1L) {
            return 1;
        }
        return (int) Math.min(maxSlots, Long.highestOneBit(fitting));
    }

    private static long g1RegionBytes() {
        try {
            HotSpotDiagnosticMXBean diagnostics = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (diagnostics == null || !Boolean.parseBoolean(diagnostics.getVMOption("UseG1GC").getValue())) {
                return -1L;
            }
            return Long.parseLong(diagnostics.getVMOption("G1HeapRegionSize").getValue());
        } catch (RuntimeException | LinkageError unreadable) {
            return -1L;
        }
    }

    private static long longArrayHeaderBytes() {
        try {
            return Class.forName("sun.misc.Unsafe").getField("ARRAY_LONG_BASE_OFFSET").getInt(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unreadable) {
            return -1L;
        }
    }
}
