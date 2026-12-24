package art.arcane.volmlib.nativelib.terrain;

import java.util.concurrent.CompletableFuture;
import org.bukkit.Chunk;

/** A chunk asked for with a ticket of its own, which keeps it loaded until the request is closed. */
public interface NativeChunkRequest extends AutoCloseable {
    /** Completes with null when the server gave the chunk up. */
    CompletableFuture<Chunk> chunk();

    /** Lets go of the chunk, whether it has arrived or not. Works on any thread and more than once. */
    @Override
    void close();
}
