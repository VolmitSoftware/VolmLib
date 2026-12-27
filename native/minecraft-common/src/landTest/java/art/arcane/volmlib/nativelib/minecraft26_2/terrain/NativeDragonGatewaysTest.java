package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeDragonGateway;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeDragonGatewaysTest {
    private static final BlockPos WEST = new BlockPos(-200, 90, 8);
    /** Its frame reaches into the chunk to the east. */
    private static final BlockPos NORTH = new BlockPos(31, 95, -180);
    private static final List<NativeDragonGateway> GATEWAYS = List.of(
            new NativeDragonGateway(-200, 90, 8, -198, 85, 9),
            new NativeDragonGateway(31, 95, -180, 33, 94, -181));

    private final ServerLevel level = mock(ServerLevel.class);
    private final ServerChunkCache chunks = mock(ServerChunkCache.class);
    private final Set<ChunkPos> loaded = new HashSet<>();
    private final Set<ChunkPos> elsewhere = new HashSet<>();
    private final NativeDragonGateways gateways = new NativeDragonGateways((x, z) -> !elsewhere.contains(new ChunkPos(x, z)));

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before
    public void prepare() throws ReflectiveOperationException {
        ServerPlayer player = player(0D);
        when(level.players()).thenReturn(List.of(player));
        when(level.getChunkSource()).thenReturn(chunks);
        when(level.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
        when(chunks.getChunkNow(anyInt(), anyInt())).thenAnswer(call ->
                loaded.contains(new ChunkPos(call.getArgument(0), call.getArgument(1))) ? mock(LevelChunk.class) : null);
    }

    @Test
    public void allOpenTogetherOnceTheirChunksAreLoaded() {
        assertEquals(List.of(), look());
        verify(chunks).addTicketWithRadius(TicketType.PORTAL, new ChunkPos(-13, 0), 1);
        verify(chunks).addTicketWithRadius(TicketType.PORTAL, new ChunkPos(1, -12), 1);

        loaded.add(new ChunkPos(-13, 0));
        loaded.add(new ChunkPos(1, -12));
        assertEquals(List.of(), look());

        loaded.add(new ChunkPos(2, -12));
        assertEquals(List.of(WEST, NORTH), look());
    }

    @Test
    public void anOpenGatewayStaysAsItIsAndNoChunkIsLoadedAgain() {
        loaded.addAll(List.of(new ChunkPos(-13, 0), new ChunkPos(1, -12), new ChunkPos(2, -12)));
        assertEquals(List.of(WEST, NORTH), look());
        when(level.getBlockState(WEST)).thenReturn(Blocks.END_GATEWAY.defaultBlockState());
        assertEquals(List.of(NORTH), look());

        loaded.clear();
        assertEquals(List.of(), look());
        verify(chunks, never()).addTicketWithRadius(any(), any(), anyInt());
    }

    @Test
    public void aChunkThatRunsInAnotherPlaceOfTheServerCountsAsNotLoaded() {
        loaded.addAll(List.of(new ChunkPos(-13, 0), new ChunkPos(1, -12), new ChunkPos(2, -12)));
        elsewhere.add(new ChunkPos(2, -12));
        assertEquals(List.of(), look());

        elsewhere.clear();
        assertEquals(List.of(WEST, NORTH), look());
        elsewhere.add(new ChunkPos(-13, 0));
        assertEquals(List.of(NORTH), look());
    }

    @Test
    public void nothingHappensWithoutPlayers() {
        when(level.players()).thenReturn(List.of());

        assertEquals(List.of(), look());
        verify(chunks, never()).getChunkNow(anyInt(), anyInt());
        verify(chunks, never()).addTicketWithRadius(any(), any(), anyInt());
    }

    @Test
    public void playersTooFarForTheGameSeeItToo() throws ReflectiveOperationException {
        ServerPlayer near = player(63D * 63D);
        ServerPlayer far = player(64D * 64D);
        when(level.players()).thenReturn(List.of(near, far));
        loaded.addAll(List.of(new ChunkPos(-13, 0), new ChunkPos(1, -12), new ChunkPos(2, -12)));

        look();

        ArgumentCaptor<ClientboundLevelEventPacket> shown = ArgumentCaptor.forClass(ClientboundLevelEventPacket.class);
        verify(near.connection, never()).send(any());
        verify(far.connection, times(2)).send(shown.capture());
        assertEquals(List.of(WEST, NORTH), shown.getAllValues().stream().map(ClientboundLevelEventPacket::getPos).toList());
        assertEquals(3000, shown.getValue().getType());
    }

    @Test
    public void onlyTheWayBackThroughAnOwnGatewayIsKnown() {
        assertEquals(new BlockPos(33, 94, -181), NativeDragonGateways.returnPosition(GATEWAYS, NORTH));
        assertNull(NativeDragonGateways.returnPosition(GATEWAYS, NORTH.above()));
        assertNull(NativeDragonGateways.returnPosition(List.of(), NORTH));
    }

    /** Ten ticks, of which one looks. */
    private List<BlockPos> look() {
        for (int tick = 1; tick < 10; tick++) {
            assertEquals(List.of(), gateways.missing(level, () -> GATEWAYS));
        }
        return gateways.missing(level, () -> GATEWAYS);
    }

    private static ServerPlayer player(double distance) throws ReflectiveOperationException {
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.distanceToSqr(any(Vec3.class))).thenReturn(distance);
        Field connection = ServerPlayer.class.getField("connection");
        connection.set(player, mock(ServerGamePacketListenerImpl.class));
        return player;
    }
}
