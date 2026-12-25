package art.arcane.volmlib.nativelib.terrain;

import art.arcane.volmlib.nativelib.NativeBinding;
import org.bukkit.Chunk;
import org.bukkit.generator.ChunkGenerator;

@NativeBinding("terrain.NativeTerrainAccessImpl")
public interface NativeTerrainAccess extends NativeBiomeAccess {
    boolean applyChunkBlocks(Chunk chunk, BukkitTerrainBuffer data);

    boolean applyChunkDataBlocks(ChunkGenerator.ChunkData chunkData, NativeSectionVolume data);
}
