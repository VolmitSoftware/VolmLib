package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class CNGSignedCacheAllocationTest {
    @Test
    public void firstTwoDimensionalSampleAllocatesOnlyItsRootTable() throws Exception {
        List<ScratchPool.Lease> others = new ArrayList<>();
        try {
            ScratchPool.Lease caches = soleIdleCaches(others);
            CNG graph = CNG.signatureDouble(new RNG(17L));
            graph.noiseFastSigned2D(-37.25D, 91.75D);
            assertNotNull(field(caches, "owners2D"));
            assertNotNull(field(caches, "entries2D"));
            assertNull(field(caches, "owners3D"));
            assertNull(field(caches, "entries3D"));
            Object first = field(caches, "entries2D");
            graph.noiseFastSigned2D(-37.25D, 91.75D);
            graph.getFracture().scale(0.75D);
            graph.noiseFastSigned2D(-37.25D, 91.75D);
            assertSame(first, field(caches, "entries2D"));
            graph.noiseFastSigned3D(-37.25D, -192.5D, 91.75D);
            assertNotNull(field(caches, "owners3D"));
            assertNotNull(field(caches, "entries3D"));
            assertSame(first, field(caches, "entries2D"));
        } finally {
            others.forEach(ScratchPool.Lease::release);
        }
    }

    @Test
    public void threeDimensionalFracturesUseSmallTwoDimensionalMemoWithoutRootTable() throws Exception {
        List<ScratchPool.Lease> others = new ArrayList<>();
        try {
            ScratchPool.Lease caches = soleIdleCaches(others);
            CNG graph = CNG.signatureDouble(new RNG(31L));
            graph.noiseFastSigned3D(-37.25D, -192.5D, 91.75D);
            assertNotNull(field(caches, "owners3D"));
            assertNotNull(field(caches, "entries3D"));
            assertNull(field(caches, "owners2D"));
            assertNull(field(caches, "entries2D"));
            Object first = field(caches, "entries3D");
            graph.noiseFastSigned2D(-37.25D, 91.75D);
            assertNotNull(field(caches, "owners2D"));
            assertNotNull(field(caches, "entries2D"));
            assertSame(first, field(caches, "entries3D"));
        } finally {
            others.forEach(ScratchPool.Lease::release);
        }
    }

    private static ScratchPool.Lease soleIdleCaches(List<ScratchPool.Lease> others) throws Exception {
        Field poolField = CNG.class.getDeclaredField("SIGNED_CACHES");
        poolField.setAccessible(true);
        ScratchPool<?> pool = (ScratchPool<?>) poolField.get(null);
        while (true) {
            ScratchPool.Lease caches = pool.acquire();
            if (field(caches, "entries2D") == null && field(caches, "entries3D") == null) {
                caches.release();
                return caches;
            }
            others.add(caches);
        }
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
