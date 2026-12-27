package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** Loads a finished chunk with its entities and holds it, on servers with the chunk system of the game. Never makes a chunk. */
public final class NativeSavedChunk implements AutoCloseable {
    private static final TicketType<ChunkPos> TICKET = TicketType.create("volmlib_saved_chunk", Comparator.comparingLong(ChunkPos::toLong));
    private static final long POLL_MILLIS = 10;

    private final ServerLevel level;
    private final ChunkPos position;
    private final CompletableFuture<LevelChunk> chunk;
    // Only the server thread touches these two.
    private boolean held;
    private boolean closed;

    /** Works on any thread. A chunk keeps equal tickets once, so ask once for each chunk at a time. */
    public NativeSavedChunk(ServerLevel level, int chunkX, int chunkZ) {
        this.level = level;
        this.position = new ChunkPos(chunkX, chunkZ);
        this.chunk = CompletableFuture.supplyAsync(this::isFinished, level.getServer())
                .thenCompose(Function.identity())
                .thenComposeAsync(this::load, level.getServer());
    }

    /** Gives null for a chunk that was never finished. */
    public CompletableFuture<LevelChunk> chunk() {
        return chunk;
    }

    /** Gives false for a chunk that was never finished. */
    public CompletableFuture<Boolean> loaded() {
        return chunk.thenApply(Objects::nonNull);
    }

    /** Completes once the light follows what is written into the chunk now. */
    public CompletableFuture<?> light() {
        return level.getChunkSource().getLightEngine().waitForPendingTasks(position.x, position.z);
    }

    private CompletableFuture<Boolean> isFinished() {
        if (level.getChunkSource().getChunkNow(position.x, position.z) != null) {
            return CompletableFuture.completedFuture(true);
        }
        CollectFields fields = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
        return level.getChunkSource().chunkScanner().scanChunk(position, fields).thenApply(ignored -> isFull(fields.getResult()));
    }

    static boolean isFull(Tag saved) {
        if (!(saved instanceof CompoundTag chunk)) {
            return false;
        }
        String status = chunk.getString("Status");
        return status.equals("minecraft:full") || status.equals("full");
    }

    private CompletableFuture<LevelChunk> load(boolean finished) {
        if (!finished || closed) {
            return CompletableFuture.completedFuture(null);
        }
        held = true;
        level.getChunkSource().addRegionTicket(TICKET, position, 0, position);
        return level.getChunkSource().getChunkFutureMainThread(position.x, position.z, ChunkStatus.FULL, true)
                .thenComposeAsync(ignored -> withEntities(), level.getServer());
    }

    private CompletableFuture<LevelChunk> withEntities() {
        LevelChunk loaded = level.getChunkSource().getChunkNow(position.x, position.z);
        if (loaded == null || level.areEntitiesLoaded(position.toLong())) {
            return CompletableFuture.completedFuture(loaded);
        }
        Executor later = CompletableFuture.delayedExecutor(POLL_MILLIS, TimeUnit.MILLISECONDS, level.getServer());
        return CompletableFuture.supplyAsync(this::withEntities, later).thenCompose(Function.identity());
    }

    /** Works on any thread and more than once, whether the chunk has arrived or not. */
    @Override
    public void close() {
        level.getServer().execute(() -> {
            closed = true;
            if (held) {
                held = false;
                level.getChunkSource().removeRegionTicket(TICKET, position, 0, position);
            }
        });
    }
}
