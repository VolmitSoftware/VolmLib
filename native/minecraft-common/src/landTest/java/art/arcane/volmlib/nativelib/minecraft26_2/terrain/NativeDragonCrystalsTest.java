package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.phys.AABB;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeDragonCrystalsTest {
    private static final List<NativeDragonCrystal> CRYSTALS = List.of(
            new NativeDragonCrystal(-1, 90, 15, true),
            new NativeDragonCrystal(-16, 91, 0, false),
            new NativeDragonCrystal(0, 92, 16, true));

    private final ServerLevel level = mock(ServerLevel.class);
    private final EndCrystal summoner = mock(EndCrystal.class);
    private final List<EndCrystal> protectedCrystals = new ArrayList<>();

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void aChunkGetsAllCrystalsThatStandInIt() {
        List<String> places = new ArrayList<>();
        WorldGenRegion region = mock(WorldGenRegion.class);
        when(region.getCenter()).thenReturn(new ChunkPos(-1, 0));
        when(region.getLevel()).thenReturn(level);
        try (MockedConstruction<EndCrystal> made = made(places)) {
            NativeDragonCrystals.generate(region, CRYSTALS);

            assertEquals(List.of("-0.5 90.0 15.5", "-15.5 91.0 0.5"), places);
            for (EndCrystal crystal : made.constructed()) {
                verify(region).addFreshEntity(crystal);
                verify(crystal, never()).setBeamTarget(any());
            }
        }
    }

    @Test
    public void theFightLooksOnlyAroundItsOwnCrystals() {
        List<EndSpikeFeature.EndSpike> spikes = NativeDragonCrystals.spikes(CRYSTALS);

        assertEquals(2, spikes.size());
        AABB first = spikes.getFirst().getTopBoundingBox();
        assertTrue(first.intersects(-1.5, 90, 14.5, 0.5, 92, 16.5));
        assertFalse(first.intersects(-4.5, 90, 14.5, -2.5, 92, 16.5));
        assertEquals(91, spikes.getLast().getHeight());
    }

    @Test
    public void aBeamPointsAtThePlaceBeforeItsCrystalReturns() {
        assertTrue(summon(40));
        verify(summoner).setBeamTarget(new BlockPos(0, 92, 16));
        assertTrue(summon(41));
        assertTrue(summon(78));
        verify(level, never()).addFreshEntity(any());
    }

    @Test
    public void aCrystalReplacesTheOneThatIsLeftAndTouchesNoBlock() {
        EndCrystal old = mock(EndCrystal.class);
        List<String> places = new ArrayList<>();
        when(level.getEntitiesOfClass(eq(EndCrystal.class), any())).thenReturn(List.of(old, summoner));
        try (MockedConstruction<EndCrystal> made = made(places)) {
            assertTrue(summon(39));

            assertEquals(List.of("-0.5 90.0 15.5"), places);
            EndCrystal crystal = made.constructed().getFirst();
            verify(old).discard();
            verify(summoner, never()).discard();
            verify(crystal).setBeamTarget(new BlockPos(0, 128, 0));
            assertEquals(List.of(crystal), protectedCrystals);
            verify(level).addFreshEntity(crystal);
        }
        verify(level, never()).removeBlock(any(), Mockito.anyBoolean());
        verify(level, never()).setBlock(any(), any(), Mockito.anyInt(), Mockito.anyInt());
    }

    @Test
    public void theGameGoesOnAfterTheLastCrystal() {
        assertFalse(summon(80));
        assertFalse(NativeDragonCrystals.summon(level, List.of(summoner), 0, List.of(CRYSTALS.get(1)), protectedCrystals::add));
        verify(summoner, never()).setBeamTarget(any());
    }

    private boolean summon(int time) {
        return NativeDragonCrystals.summon(level, List.of(summoner), time, CRYSTALS, protectedCrystals::add);
    }

    private static MockedConstruction<EndCrystal> made(List<String> places) {
        return Mockito.mockConstruction(EndCrystal.class, (crystal, context) -> places.add(
                context.arguments().get(1) + " " + context.arguments().get(2) + " " + context.arguments().get(3)));
    }
}
