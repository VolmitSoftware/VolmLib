package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.LongUnaryOperator;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

public class DragonGatewayAdviceTest {
    private static final BlockPos GATEWAY = new BlockPos(-200, 90, 8);
    private static final BlockPos RETURN = new BlockPos(-198, 85, 9);
    private static ChunkGenerator generator;

    @BeforeClass
    public static void install() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        NativeGenerationHooks.moveDragonGateways(new ByteBuddy(), ClassReloadingStrategy.of(ByteBuddyAgent.install()),
                generator().getClass().getName());
    }

    @Before
    public void prepare() {
        generator = generator();
    }

    @Test
    public void theRingStaysClosedWhereTheGeneratorHasGateways() throws Exception {
        when(((BooleanSupplier) generator).getAsBoolean()).thenReturn(true);
        assertEquals(0, openedOnTheRing(generator));
    }

    @Test
    public void everyOtherGeneratorOpensTheRing() throws Exception {
        when(((BooleanSupplier) generator).getAsBoolean()).thenReturn(false);
        assertEquals(1, openedOnTheRing(generator));
        assertEquals(1, openedOnTheRing(mock(FlatLevelSource.class)));
    }

    @Test
    public void theFightOpensWhatTheGeneratorMissesOnceADragonDied() throws Exception {
        ServerLevel level = level(generator);
        EnderDragonFight fight = fight(level);
        when(((Callable<?>) generator).call()).thenAnswer(call -> List.of(GATEWAY));

        fight.tick();
        verify((Callable<?>) generator, never()).call();
        verify(level, never()).levelEvent(anyInt(), any(), anyInt());

        fight.hasPreviouslyKilledDragon = true;
        fight.tick();
        verify(level).levelEvent(LevelEvent.ANIMATION_END_GATEWAY_SPAWN, GATEWAY, 0);
    }

    @Test
    public void theWayBackEndsWhereTheGeneratorWantsIt() throws Exception {
        when(((LongUnaryOperator) generator).applyAsLong(GATEWAY.asLong())).thenReturn(RETURN.asLong());
        assertEquals(RETURN, exit(level(generator), GATEWAY));
        assertEquals(GATEWAY.above(4), exit(level(generator), GATEWAY.above()));
        assertEquals(GATEWAY.above(3), exit(level(mock(FlatLevelSource.class)), GATEWAY));
    }

    private static int openedOnTheRing(ChunkGenerator generator) throws Exception {
        ServerLevel level = level(generator);
        EnderDragonFight fight = fight(level);
        fight.gateways.add(0);
        Method open = EnderDragonFight.class.getDeclaredMethod("spawnNewGateway");
        open.setAccessible(true);
        open.invoke(fight);
        return 1 - fight.gateways.size();
    }

    private static BlockPos exit(ServerLevel level, BlockPos gateway) throws Exception {
        Method search = TheEndGatewayBlockEntity.class.getDeclaredMethod("findExitPosition", Level.class, BlockPos.class);
        search.setAccessible(true);
        return (BlockPos) search.invoke(null, level, gateway);
    }

    private static EnderDragonFight fight(ServerLevel level) {
        EnderDragonFight fight = EnderDragonFight.createDefault();
        fight.level = level;
        fight.dragonEvent = mock(ServerBossEvent.class);
        return fight;
    }

    private static ChunkGenerator generator() {
        ChunkGenerator mocked = mock(ChunkGenerator.class, withSettings()
                .extraInterfaces(BooleanSupplier.class, Callable.class, LongUnaryOperator.class));
        when(((LongUnaryOperator) mocked).applyAsLong(anyLong())).thenAnswer(call -> call.getArgument(0));
        return mocked;
    }

    private static ServerLevel level(ChunkGenerator generator) {
        ServerChunkCache chunks = mock(ServerChunkCache.class);
        when(chunks.getGenerator()).thenReturn(generator);
        ServerLevel level = mock(ServerLevel.class);
        when(level.getChunkSource()).thenReturn(chunks);
        when(level.registryAccess()).thenReturn(RegistryAccess.EMPTY);
        return level;
    }
}
