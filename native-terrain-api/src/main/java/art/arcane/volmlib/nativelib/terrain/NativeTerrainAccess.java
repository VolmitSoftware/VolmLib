package art.arcane.volmlib.nativelib.terrain;

import art.arcane.volmlib.nativelib.NativeBinding;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@NativeBinding("terrain.NativeTerrainAccessImpl")
public interface NativeTerrainAccess extends NativeBiomeAccess {
    boolean applyChunkBlocks(Chunk chunk, BukkitTerrainBuffer data);

    boolean applyChunkDataBlocks(ChunkGenerator.ChunkData chunkData, NativeSectionVolume data);

    /** Gives every block entity a fresh start. A container that is replaced would roll its loot table and drop everything. */
    void resetBlockEntities(Chunk chunk);

    /** Gives the work that puts the biomes of now back. Both run on the owner thread. */
    Runnable rememberBiomes(Chunk chunk);

    /** Call on the owner thread while the old blocks still stand. Starts of unloaded chunks are read from storage. */
    CompletableFuture<ReferencedStructures> referencedStructures(Chunk chunk);

    /** @param terrain asked for once, in the scope of that chunk, when something looks at its blocks */
    ReplacedGround replacedGround(World world, int chunkX, int chunkZ, Supplier<BukkitTerrainBuffer> terrain);

    /**
     * Places structures and features on the new ground of the chunk, features of the chunks around it included. Not for a
     * server thread, water planning can take minutes. The caller scopes the runtime that made the terrain. What it gives
     * writes the biomes of the new ground too.
     */
    PlacedContent placeContent(ReferencedStructures structures, ReplacedSurroundings surroundings);

    /** The structures that the old chunk refers to. */
    interface ReferencedStructures {
    }

    /** The new terrain of one chunk, before structures and features. */
    interface ReplacedGround {
    }

    /** The replaced chunk and those around it. */
    interface ReplacedSurroundings {
        ReplacedGround ground(int chunkX, int chunkZ);

        /** Runs work in the generation scope of a chunk. */
        void within(int chunkX, int chunkZ, Runnable work);
    }

    /** Both methods run on the owner thread, the second one once the entities of the old chunk are gone. */
    interface PlacedContent {
        PlacedContent NONE = new PlacedContent() {
            @Override
            public void writeTo(Chunk chunk) {
            }

            @Override
            public void addEntities() {
            }
        };

        void writeTo(Chunk chunk);

        void addEntities();
    }
}
