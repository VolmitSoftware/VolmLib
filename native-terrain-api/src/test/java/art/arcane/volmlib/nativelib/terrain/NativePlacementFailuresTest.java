package art.arcane.volmlib.nativelib.terrain;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NativePlacementFailuresTest {
    private static final String VILLAGE = "minecraft:village_plains";

    @Test
    public void aStructureCountsOnceForEveryChunkItReaches() {
        Set<NativePlacementFailures.UnplacedStructure> unplaced = new HashSet<>();
        try (NativeGenerationScope collecting = NativePlacementFailures.collectUnplaced(unplaced)) {
            NativePlacementFailures.unplaced(VILLAGE, 4, 5);
            NativePlacementFailures.unplaced(VILLAGE, 4, 5);
            NativePlacementFailures.unplaced(VILLAGE, 40, 5);
        }
        assertEquals(Set.of(new NativePlacementFailures.UnplacedStructure(VILLAGE, 4, 5),
                new NativePlacementFailures.UnplacedStructure(VILLAGE, 40, 5)), unplaced);
    }

    @Test
    public void onlyTheOpenScopeOfThisThreadCollects() throws Exception {
        Set<NativePlacementFailures.UnplacedStructure> outer = new HashSet<>();
        Set<NativePlacementFailures.UnplacedStructure> inner = new HashSet<>();
        try (NativeGenerationScope collectingOuter = NativePlacementFailures.collectUnplaced(outer)) {
            try (NativeGenerationScope collectingInner = NativePlacementFailures.collectUnplaced(inner)) {
                Thread other = new Thread(() -> NativePlacementFailures.unplaced(VILLAGE, 1, 1));
                other.start();
                other.join();
            }
            NativePlacementFailures.unplaced(VILLAGE, 4, 5);
        }
        NativePlacementFailures.unplaced(VILLAGE, 9, 9);
        assertTrue(inner.isEmpty());
        assertEquals(1, outer.size());
    }
}
