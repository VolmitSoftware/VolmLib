package art.arcane.volmlib.util.matter.slices;

import art.arcane.volmlib.util.matter.IrisMatter;
import art.arcane.volmlib.util.matter.MatterSlice;
import art.arcane.volmlib.util.matter.MatterStructurePOI;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class StructurePOIMatterTest {
    @Test
    public void structurePoiSliceIsCreatedAtTheMatterSize() {
        IrisMatter matter = new IrisMatter(16, 8, 16);

        MatterSlice<MatterStructurePOI> slice = matter.slice(MatterStructurePOI.class);
        slice.set(15, 7, 15, MatterStructurePOI.BURIED_TREASURE);

        assertEquals(16, slice.getWidth());
        assertEquals(8, slice.getHeight());
        assertEquals(16, slice.getDepth());
        assertSame(MatterStructurePOI.BURIED_TREASURE, slice.get(15, 7, 15));
    }
}
