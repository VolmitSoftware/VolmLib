package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalPiece;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NativeContentReplacementTest {
    private final ChunkPos target = new ChunkPos(0, 0);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void aPortalReachingInIsPlacedFromTheChunkItStandsIn() {
        assertEquals(new ChunkPos(1, 0), NativeContentReplacement.spillOrigin(portal(14, 24), target));
    }

    @Test
    public void aPortalOfThisChunkOrOneThatStaysOutsideNeedsNoOtherChunk() {
        assertNull(NativeContentReplacement.spillOrigin(portal(8, 20), target));
        assertNull(NativeContentReplacement.spillOrigin(portal(17, 27), target));
    }

    @Test
    public void aPoolFeatureIsPlacedFromItsChunkWhenItCanReachThisOne() {
        assertEquals(new ChunkPos(1, 0), NativeContentReplacement.spillOrigin(
                pool(mock(FeaturePoolElement.class), 20), target));
        assertNull(NativeContentReplacement.spillOrigin(pool(mock(FeaturePoolElement.class), 30), target));
    }

    @Test
    public void ordinaryPoolPiecesAreClippedPerChunk() {
        assertNull(NativeContentReplacement.spillOrigin(pool(mock(StructurePoolElement.class), 16), target));
    }

    private static StructurePiece portal(int minX, int maxX) {
        RuinedPortalPiece piece = mock(RuinedPortalPiece.class);
        when(piece.getBoundingBox()).thenReturn(new BoundingBox(minX, 60, 2, maxX, 70, 10));
        return piece;
    }

    private static StructurePiece pool(StructurePoolElement element, int x) {
        PoolElementStructurePiece piece = mock(PoolElementStructurePiece.class);
        when(piece.getElement()).thenReturn(element);
        when(piece.getBoundingBox()).thenReturn(new BoundingBox(x, 60, 4, x, 60, 4));
        return piece;
    }
}
