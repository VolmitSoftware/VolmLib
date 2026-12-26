package art.arcane.volmlib.nativelib.common.block;

import art.arcane.volmlib.nativelib.block.SurvivalAnswer;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GroundSurvivalTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // Purpur reads the world from the border for snow and cactus and keeps the vanilla rule when there is none.
    @Test
    public void aRuleThatReadsTheWorldBorderIsAnsweredWithoutAWorld() {
        BlockState plant = mock(BlockState.class);
        when(plant.getBlock()).thenReturn(Blocks.SNOW);
        when(plant.canSurvive(any(), any())).thenAnswer(call ->
                call.<LevelReader>getArgument(0).getWorldBorder().world == null);

        assertEquals(SurvivalAnswer.SURVIVES,
                new GroundSurvival().canSurviveOn(plant, Blocks.BLUE_ICE.defaultBlockState()));
    }
}
