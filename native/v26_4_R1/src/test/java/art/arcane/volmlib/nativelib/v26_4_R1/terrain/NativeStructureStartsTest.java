package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeStructureStartsTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void removingAStartLeavesTheChunkWithoutThatStructure() {
        ChunkAccess chunk = mock(ChunkAccess.class);
        Structure removed = mock(Structure.class);
        Structure kept = mock(Structure.class);
        StructureStart keptStart = mock(StructureStart.class);
        when(chunk.getAllStarts()).thenReturn(Map.of(removed, mock(StructureStart.class), kept, keptStart));

        NativeStructureStarts.remove(chunk, removed);

        verify(chunk).setAllStarts(Map.of(kept, keptStart));
    }

    @Test
    public void removingAnAbsentStartDoesNotTouchTheChunk() {
        ChunkAccess chunk = mock(ChunkAccess.class);
        when(chunk.getAllStarts()).thenReturn(Map.of());

        NativeStructureStarts.remove(chunk, mock(Structure.class));

        verify(chunk, never()).setAllStarts(any());
    }
}
