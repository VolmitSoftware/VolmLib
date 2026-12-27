package art.arcane.volmlib.nativelib.terrain;

import java.util.concurrent.CompletableFuture;

/** A request for a finished chunk. The chunk is null when there is none, and comes with its entities otherwise. */
public interface NativeSavedChunkRequest extends NativeChunkRequest {
    /** Completes once the light follows what is written into the chunk now. A chunk that goes earlier is saved with the old light. */
    CompletableFuture<?> light();
}
