package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.bukkit.craftbukkit.CraftChunk;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.InOrder;

import java.util.Set;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NativeBlockEntityResetTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void anOldContainerIsReplacedByAnEmptyOne() {
        BlockPos chest = new BlockPos(3, 70, 5);
        LevelChunk target = mock(LevelChunk.class);
        CraftChunk chunk = mock(CraftChunk.class);
        when(chunk.getHandle(ChunkStatus.FULL)).thenReturn(target);
        when(target.getBlockEntitiesPos()).thenReturn(Set.of(chest));

        mock(NativeTerrainAccessImpl.class, CALLS_REAL_METHODS).resetBlockEntities(chunk);

        InOrder order = inOrder(target);
        order.verify(target).removeBlockEntity(chest);
        order.verify(target).getBlockEntity(chest, LevelChunk.EntityCreationType.IMMEDIATE);
    }
}
