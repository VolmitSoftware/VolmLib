package art.arcane.volmlib.nativelib.terrain;

import java.util.Set;

/**
 * Lets the generator decide what one failed native placement means. The registered handler returns to skip the
 * placement, or throws to stop the chunk. With no handler every failure stops the chunk.
 */
public final class NativePlacementFailures {
    private static final ThreadLocal<Set<UnplacedStructure>> UNPLACED = new ThreadLocal<>();
    private static volatile Handler handler;

    private NativePlacementFailures() {
    }

    public static void register(Handler registered) {
        handler = registered;
    }

    public static void skip(Throwable failure, String kind, String id, int x, int z) {
        Handler current = handler;
        if (current != null) {
            current.skip(failure, kind, id, x, z);
            return;
        }
        if (failure instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failure instanceof Error error) {
            throw error;
        }
        throw new IllegalStateException(kind + " " + id + " failed at " + x + "," + z, failure);
    }

    /** Collects the structures that fail on this thread until the scope closes. */
    public static NativeGenerationScope collectUnplaced(Set<UnplacedStructure> collector) {
        Set<UnplacedStructure> outer = UNPLACED.get();
        UNPLACED.set(collector);
        return () -> {
            if (outer == null) {
                UNPLACED.remove();
            } else {
                UNPLACED.set(outer);
            }
        };
    }

    /** Called by a structure stage once {@link #skip} has let it leave a structure out. */
    public static void unplaced(String structureKey, int startChunkX, int startChunkZ) {
        Set<UnplacedStructure> collector = UNPLACED.get();
        if (collector != null) {
            collector.add(new UnplacedStructure(structureKey, startChunkX, startChunkZ));
        }
    }

    /** The start chunk makes a structure one entry, however many chunks it reaches. */
    public record UnplacedStructure(String structureKey, int startChunkX, int startChunkZ) {
    }

    @FunctionalInterface
    public interface Handler {
        void skip(Throwable failure, String kind, String id, int x, int z);
    }
}
