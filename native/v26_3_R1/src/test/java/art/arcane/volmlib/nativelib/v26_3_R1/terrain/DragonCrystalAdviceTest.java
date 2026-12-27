package art.arcane.volmlib.nativelib.v26_3_R1.terrain;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.end.DragonRespawnStage;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

public class DragonCrystalAdviceTest {
    private static ChunkGenerator generator;
    private final EndCrystal summoner = mock(EndCrystal.class);

    @BeforeClass
    public static void install() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        NativeGenerationHooks.moveDragonCrystals(new ByteBuddy(), ClassReloadingStrategy.of(ByteBuddyAgent.install()),
                generator().getClass().getName());
    }

    @Before
    public void prepare() {
        generator = generator();
    }

    @Test
    public void theFightCountsTheCrystalsOfTheGenerator() {
        List<EndSpikeFeature.EndSpike> own = List.of(new EndSpikeFeature.EndSpike(5, 6, 1, 90, false));
        when(((Supplier<?>) generator).get()).thenAnswer(call -> own);

        assertSame(own, EndSpikeFeature.getSpikesForLevel(level(generator)));
    }

    @Test
    public void aGeneratorWithoutCrystalsAndEveryOtherOneKeepThePillars() {
        when(((Supplier<?>) generator).get()).thenReturn(null);
        assertEquals(10, EndSpikeFeature.getSpikesForLevel(level(generator)).size());
        assertEquals(10, EndSpikeFeature.getSpikesForLevel(level(mock(FlatLevelSource.class))).size());
        assertEquals(10, EndSpikeFeature.getSpikesForLevel(mock(WorldGenRegion.class)).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void theGeneratorMayTakeATickOfTheSummoning() {
        when(((BiFunction<List<EndCrystal>, Integer, Boolean>) generator).apply(List.of(summoner), 80)).thenReturn(true);
        when(((Supplier<?>) generator).get()).thenReturn(null);
        ServerLevel level = level(generator);

        tick(level, 80);
        verify(summoner, never()).setBeamTarget(any());
        tick(level, 40);
        verify(summoner).setBeamTarget(any(BlockPos.class));
    }

    @Test
    public void otherWorldsSummonAsBefore() {
        tick(level(mock(FlatLevelSource.class)), 80);
        verify(summoner).setBeamTarget(any(BlockPos.class));
        verify((BiFunction<?, ?, ?>) generator, never()).apply(any(), any());
    }

    private void tick(ServerLevel level, int time) {
        DragonRespawnStage.SUMMONING_PILLARS.tick(level, mock(EnderDragonFight.class), List.of(summoner), time);
    }

    private static ChunkGenerator generator() {
        ChunkGenerator mocked = mock(ChunkGenerator.class, withSettings().extraInterfaces(Supplier.class, BiFunction.class));
        when(((BiFunction<?, ?, ?>) mocked).apply(any(), any())).thenAnswer(call -> false);
        return mocked;
    }

    private static ServerLevel level(ChunkGenerator generator) {
        ServerChunkCache chunks = mock(ServerChunkCache.class);
        when(chunks.getGenerator()).thenReturn(generator);
        ServerLevel level = mock(ServerLevel.class);
        when(level.getChunkSource()).thenReturn(chunks);
        return level;
    }
}
