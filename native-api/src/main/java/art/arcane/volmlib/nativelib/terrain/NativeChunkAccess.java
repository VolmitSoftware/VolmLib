package art.arcane.volmlib.nativelib.terrain;

import art.arcane.volmlib.nativelib.NativeBinding;
import org.bukkit.Chunk;
import org.bukkit.World;

@NativeBinding("terrain.NativeChunkAccessImpl")
public interface NativeChunkAccess {
    boolean saveAndUnloadChunk(World world, int chunkX, int chunkZ);

    /**
     * Chebyshev radius of the chunks a FULL chunk request loads around itself, or -1 when
     * {@link #retainChunk} is unsupported.
     */
    int fullChunkDependencyRadius();

    /**
     * Keeps the chunk resident at its current status without requesting more generation than a
     * neighbouring FULL request already does. Idempotent per position.
     */
    boolean retainChunk(World world, int chunkX, int chunkZ);

    boolean releaseChunk(World world, int chunkX, int chunkZ);

    /** Asks for the chunk at FULL status and no more: a ticking ticket would raise its neighbours too. */
    NativeChunkRequest requestChunk(World world, int chunkX, int chunkZ);

    /** Loads a finished chunk and holds it at FULL status. Never makes one, and never holds up the server. */
    NativeSavedChunkRequest requestSavedChunk(World world, int chunkX, int chunkZ);

    boolean pollChunkTask(World world);

    void flushChunkIO(World world);

    void reconcilePois(Chunk chunk, boolean generated);

    /** Spigot skips a chunk on save when only its persistent data changed. */
    void markUnsaved(Chunk chunk);

    boolean clearChunkBlocks(Chunk chunk);
}
