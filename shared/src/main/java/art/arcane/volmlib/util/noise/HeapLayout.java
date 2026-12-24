package art.arcane.volmlib.util.noise;

import com.sun.management.HotSpotDiagnosticMXBean;

import java.lang.management.ManagementFactory;

/** What the running virtual machine says about its heap; -1 where it does not say. */
final class HeapLayout {
    private HeapLayout() {
    }

    static long g1RegionBytes() {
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

    static long longArrayHeaderBytes() {
        try {
            return Class.forName("sun.misc.Unsafe").getField("ARRAY_LONG_BASE_OFFSET").getInt(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unreadable) {
            return -1L;
        }
    }
}
