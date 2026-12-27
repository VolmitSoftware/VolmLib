package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeSavedChunkTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final ChunkPos POSITION = new ChunkPos(3, -4);

    private final ServerLevel level = mock(ServerLevel.class);
    private final ServerChunkCache chunks = mock(ServerChunkCache.class);
    private final LevelChunk loaded = mock(LevelChunk.class);
    private CompoundTag saved;

    @Before
    public void connect() {
        MinecraftServer server = mock(MinecraftServer.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(server).execute(any());
        when(level.getServer()).thenReturn(server);
        when(level.getChunkSource()).thenReturn(chunks);
        when(chunks.chunkScanner()).thenReturn((ChunkScanAccess) this::scan);
        when(chunks.addTicketAndLoadWithRadius(any(), eq(POSITION), eq(0))).thenAnswer(call -> {
            when(chunks.getChunkNow(3, -4)).thenReturn(loaded);
            return CompletableFuture.completedFuture(null);
        });
        when(level.areEntitiesLoaded(anyLong())).thenReturn(true);
    }

    private CompletableFuture<Void> scan(ChunkPos position, StreamTagVisitor visitor) {
        if (saved != null) {
            saved.acceptAsRoot(visitor);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Test
    public void aFinishedChunkIsLoadedAndHeldUntilTheEnd() throws Exception {
        saved = status("minecraft:full");
        NativeSavedChunk request = new NativeSavedChunk(level, 3, -4);

        assertSame(loaded, request.chunk().get(5, TimeUnit.SECONDS));
        verify(chunks, never()).removeTicketWithRadius(any(), any(), anyInt());

        request.close();
        request.close();
        verify(chunks, times(1)).removeTicketWithRadius(any(), eq(POSITION), eq(0));
    }

    @Test
    public void aChunkThatWasNeverFinishedIsNotMade() throws Exception {
        saved = status("minecraft:features");
        assertNull(new NativeSavedChunk(level, 3, -4).chunk().get(5, TimeUnit.SECONDS));
        saved = null;
        assertNull(new NativeSavedChunk(level, 3, -4).chunk().get(5, TimeUnit.SECONDS));

        verify(chunks, never()).addTicketAndLoadWithRadius(any(), any(), anyInt());
    }

    @Test
    public void aLoadedChunkNeedsNoLookAtTheDisk() throws Exception {
        when(chunks.getChunkNow(3, -4)).thenReturn(loaded);

        assertSame(loaded, new NativeSavedChunk(level, 3, -4).chunk().get(5, TimeUnit.SECONDS));

        verify(chunks, never()).chunkScanner();
        verify(chunks).addTicketAndLoadWithRadius(any(), eq(POSITION), eq(0));
    }

    @Test
    public void theChunkArrivesOnlyWithItsEntities() throws Exception {
        saved = status("minecraft:full");
        when(level.areEntitiesLoaded(POSITION.pack())).thenReturn(false);
        NativeSavedChunk request = new NativeSavedChunk(level, 3, -4);
        assertFalse(request.chunk().isDone());

        when(level.areEntitiesLoaded(POSITION.pack())).thenReturn(true);

        assertSame(loaded, request.chunk().get(5, TimeUnit.SECONDS));
    }

    @Test
    public void theFieldsOfOldAndNewVersionsAreRead() {
        CompoundTag old = new CompoundTag();
        old.putString("Status", "minecraft:full");
        assertTrue(NativeSavedChunk.isFull(old));
        assertTrue(NativeSavedChunk.isFull(status("full")));
        assertFalse(NativeSavedChunk.isFull(status("minecraft:light")));
        assertFalse(NativeSavedChunk.isFull((Tag) null));
    }

    private static CompoundTag status(String status) {
        CompoundTag chunk = new CompoundTag();
        chunk.putString("status", status);
        return chunk;
    }
}
