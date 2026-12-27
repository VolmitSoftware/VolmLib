package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeChunkAccess;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeSavedChunk;
import art.arcane.volmlib.nativelib.terrain.NativeChunkRequest;
import art.arcane.volmlib.nativelib.terrain.NativeSavedChunkRequest;
import art.arcane.volmlib.util.scheduling.FoliaScheduler;
import ca.spottedleaf.concurrentutil.util.Priority;
import ca.spottedleaf.moonrise.patches.chunk_system.io.MoonriseRegionFileIO;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkTaskScheduler;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder;
import ca.spottedleaf.moonrise.patches.chunk_system.ticket.ChunkSystemTicketType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.CraftChunk;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.data.CraftBlockData;

public class NativeChunkAccessImpl implements NativeChunkAccess {
    private static final Logger LOG = Logger.getLogger("VolmLib-Native");

    /** Spigot and CraftBukkit cannot light a rewritten chunk again, so there every block has to change on its own. */
    protected static final boolean REWRITES_CHUNKS = lightsWholeChunks(ThreadedLevelLightEngine.class);

    protected final BlockData AIR = Material.AIR.createBlockData();

    @Override
    public boolean saveAndUnloadChunk(World world, int x, int z) {
        try {
            ServerLevel level = ((CraftWorld) world).getHandle();
            ChunkHolderManager chm = level.moonrise$getChunkTaskScheduler().chunkHolderManager;
            chm.processTicketUpdates();
            NewChunkHolder holder = chm.getChunkHolder(x, z);
            if (holder != null) {
                holder.save(false);
            }
            chm.processUnloads();
            return true;
        } catch (Throwable e) {
            LOG.log(Level.SEVERE, "Native chunk operation failed", e);
            return false;
        }
    }

    @Override
    public int fullChunkDependencyRadius() {
        return ChunkLevel.RADIUS_AROUND_FULL_CHUNK;
    }

    @Override
    public boolean retainChunk(World world, int x, int z) {
        return ticketManager(world).addTicketAtLevel(RetainTicket.TYPE, x, z, ChunkHolderManager.MAX_TICKET_LEVEL, null);
    }

    @Override
    public boolean releaseChunk(World world, int x, int z) {
        return ticketManager(world).removeTicketAtLevel(RetainTicket.TYPE, x, z, ChunkHolderManager.MAX_TICKET_LEVEL, null);
    }

    @Override
    public NativeChunkRequest requestChunk(World world, int x, int z) {
        ChunkRequest request = new ChunkRequest(((CraftWorld) world).getHandle().moonrise$getChunkTaskScheduler(), x, z);
        request.start();
        return request;
    }

    @Override
    public NativeSavedChunkRequest requestSavedChunk(World world, int x, int z) {
        ServerLevel level = ((CraftWorld) world).getHandle();
        if (!REWRITES_CHUNKS) {
            return new VanillaRequest(new NativeSavedChunk(level, x, z));
        }
        SavedChunkRequest request = new SavedChunkRequest(level.moonrise$getChunkTaskScheduler(), x, z);
        request.start();
        return request;
    }

    private static ChunkHolderManager ticketManager(World world) {
        return ((CraftWorld) world).getHandle().moonrise$getChunkTaskScheduler().chunkHolderManager;
    }

    private static final class RetainTicket {
        private static final TicketType TYPE = ChunkSystemTicketType.create("volmlib:retain", null, TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);
    }

    private static final class ChunkRequest implements NativeChunkRequest {
        private static final TicketType TYPE = ChunkSystemTicketType.create("volmlib:request", Long::compareTo,
                TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);
        private static final AtomicLong IDS = new AtomicLong();

        private final ChunkTaskScheduler scheduler;
        private final int x;
        private final int z;
        private final Long id = IDS.getAndIncrement();
        private final CompletableFuture<Chunk> chunk = new CompletableFuture<>();
        private final AtomicBoolean closed = new AtomicBoolean();

        private ChunkRequest(ChunkTaskScheduler scheduler, int x, int z) {
            this.scheduler = scheduler;
            this.x = x;
            this.z = z;
        }

        private void start() {
            scheduler.chunkHolderManager.addTicketAtLevel(TYPE, x, z, ChunkHolderManager.FULL_LOADED_TICKET_LEVEL, id);
            scheduler.scheduleChunkTask(x, z, this::load);
        }

        private void load() {
            try {
                // Paper answers with no chunk while the ticket is not processed yet.
                scheduler.chunkHolderManager.processTicketUpdates();
                scheduler.scheduleChunkLoad(x, z, ChunkStatus.FULL, false, Priority.NORMAL,
                        loaded -> chunk.complete(loaded == null ? null : new CraftChunk((LevelChunk) loaded)));
            } catch (Throwable failure) {
                chunk.completeExceptionally(failure);
            }
        }

        @Override
        public CompletableFuture<Chunk> chunk() {
            return chunk;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                scheduler.chunkHolderManager.removeTicketAtLevel(TYPE, x, z, ChunkHolderManager.FULL_LOADED_TICKET_LEVEL, id);
            }
        }
    }

    private static final class SavedChunkRequest implements NativeSavedChunkRequest {
        private final ChunkTaskScheduler scheduler;
        private final int x;
        private final int z;
        private final Long id = ChunkRequest.IDS.getAndIncrement();
        private final CompletableFuture<Chunk> chunk = new CompletableFuture<>();
        private boolean held;
        private boolean closed;

        private SavedChunkRequest(ChunkTaskScheduler scheduler, int x, int z) {
            this.scheduler = scheduler;
            this.x = x;
            this.z = z;
        }

        private void start() {
            scheduler.scheduleChunkLoad(x, z, false, ChunkStatus.FULL, true, Priority.NORMAL, this::arrive);
        }

        private void arrive(ChunkAccess loaded) {
            hold(loaded);
            chunk.complete(loaded == null ? null : new CraftChunk((LevelChunk) loaded));
        }

        /** Paper holds the chunk itself until this has run. */
        private synchronized void hold(ChunkAccess loaded) {
            if (loaded != null && !closed) {
                scheduler.chunkHolderManager.addTicketAtLevel(ChunkRequest.TYPE, x, z, ChunkHolderManager.FULL_LOADED_TICKET_LEVEL, id);
                held = true;
            }
        }

        @Override
        public CompletableFuture<Chunk> chunk() {
            return chunk;
        }

        /** Paper keeps a chunk that waits for its light. */
        @Override
        public CompletableFuture<?> light() {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public synchronized void close() {
            closed = true;
            if (held) {
                held = false;
                scheduler.chunkHolderManager.removeTicketAtLevel(ChunkRequest.TYPE, x, z, ChunkHolderManager.FULL_LOADED_TICKET_LEVEL, id);
            }
        }
    }

    private record VanillaRequest(NativeSavedChunk saved) implements NativeSavedChunkRequest {
        @Override
        public CompletableFuture<Chunk> chunk() {
            return saved.chunk().thenApply(loaded -> loaded == null ? null : new CraftChunk(loaded));
        }

        @Override
        public CompletableFuture<?> light() {
            return saved.light();
        }

        @Override
        public void close() {
            saved.close();
        }
    }

    @Override
    public boolean pollChunkTask(World world) {
        if (FoliaScheduler.isRegionizedRuntime(Bukkit.getServer())) {
            return false;
        }
        ServerLevel level = ((CraftWorld) world).getHandle();
        if (Thread.currentThread() != level.getServer().getRunningThread()) {
            throw new IllegalStateException("Native chunk tasks require the server lifecycle thread");
        }
        return level.getChunkSource().pollTask();
    }

    @Override
    public void flushChunkIO(World world) {
        ServerLevel level = ((CraftWorld) world).getHandle();
        try {
            MoonriseRegionFileIO.flush(level);
        } catch (NoClassDefFoundError plainBukkit) {
            level.getChunkSource().chunkMap.synchronize(true).join();
        }
    }

    @Override
    public void reconcilePois(Chunk chunk, boolean generated) {
        NativeStructurePoiUpdates.reconcile((LevelChunk) ((CraftChunk) chunk).getHandle(ChunkStatus.FULL), generated);
    }

    @Override
    public void markUnsaved(Chunk chunk) {
        ((CraftChunk) chunk).getHandle(ChunkStatus.FULL).markUnsaved();
    }

    @Override
    public boolean clearChunkBlocks(Chunk bukkitChunk) {
        if (!REWRITES_CHUNKS) {
            return false;
        }
        try {
            ServerLevel level = ((CraftWorld) bukkitChunk.getWorld()).getHandle();
            LevelChunk chunk = level.getChunk(bukkitChunk.getX(), bukkitChunk.getZ());
            removeBlockEntities(chunk);

            BlockState air = ((CraftBlockData) AIR).getState();
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                LevelChunkSection section = chunk.getSection(i);
                if (section.hasOnlyAir()) {
                    continue;
                }

                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            section.setBlockState(x, y, z, air, false);
                        }
                    }
                }
            }

            finishChunkRewrite(level, chunk);
            return true;
        } catch (Throwable e) {
            LOG.log(Level.SEVERE, "Native chunk operation failed", e);
            return false;
        }
    }

    static boolean lightsWholeChunks(Class<?> lightEngine) {
        return Arrays.stream(lightEngine.getMethods()).anyMatch((Method method) -> method.getName().equals("starlight$serverRelightChunks"));
    }

    protected void removeBlockEntities(LevelChunk chunk) {
        for (BlockPos pos : new ArrayList<>(chunk.getBlockEntities().keySet())) {
            chunk.removeBlockEntity(pos);
        }
    }

    protected void finishChunkRewrite(ServerLevel level, LevelChunk chunk) {
        NativeStructurePoiUpdates.reconcileRewritten(chunk);
        Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
        chunk.markUnsaved();
        ThreadedLevelLightEngine lightEngine = (ThreadedLevelLightEngine) level.getChunkSource().getLightEngine();
        lightEngine.starlight$serverRelightChunks(List.of(chunk.getPos()), p -> {
        }, c -> {
        });
    }
}
