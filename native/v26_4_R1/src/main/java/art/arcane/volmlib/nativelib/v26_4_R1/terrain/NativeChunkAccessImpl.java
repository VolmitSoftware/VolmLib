package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeChunkAccess;
import art.arcane.volmlib.nativelib.terrain.NativeChunkRequest;
import art.arcane.volmlib.util.scheduling.FoliaScheduler;
import ca.spottedleaf.concurrentutil.util.Priority;
import ca.spottedleaf.moonrise.patches.chunk_system.io.MoonriseRegionFileIO;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkTaskScheduler;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder;
import ca.spottedleaf.moonrise.patches.chunk_system.ticket.ChunkSystemTicketType;
import java.util.ArrayList;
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

    protected final BlockData AIR = Material.AIR.createBlockData();

    @Override
    public boolean forceEvictChunk(World world, int chunkX, int chunkZ) {
        try {
            if (!world.isChunkLoaded(chunkX, chunkZ)) {
                return true;
            }
            return world.unloadChunk(chunkX, chunkZ, true);
        } catch (Throwable e) {
            LOG.log(Level.SEVERE, "Native chunk operation failed", e);
            return false;
        }
    }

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
    public void reconcileNativeStructurePois(Chunk chunk) {
        NativeStructurePoiUpdates.reconcile((LevelChunk) ((CraftChunk) chunk).getHandle(ChunkStatus.FULL));
    }

    @Override
    public boolean clearChunkBlocks(Chunk bukkitChunk) {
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

    protected void removeBlockEntities(LevelChunk chunk) {
        for (BlockPos pos : new ArrayList<>(chunk.getBlockEntities().keySet())) {
            chunk.removeBlockEntity(pos);
        }
    }

    protected void finishChunkRewrite(ServerLevel level, LevelChunk chunk) {
        Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
        chunk.markUnsaved();
        ThreadedLevelLightEngine lightEngine = (ThreadedLevelLightEngine) level.getChunkSource().getLightEngine();
        lightEngine.starlight$serverRelightChunks(List.of(chunk.getPos()), p -> {
        }, c -> {
        });
    }
}
