package art.arcane.volmlib.nativelib.terrain;

import org.bukkit.generator.ChunkGenerator.ChunkData;

public interface BukkitTerrainBuffer {
    NativeBiome getBiome(int x, int y, int z);

    void setBiome(int x, int y, int z, NativeBiome biome);

    int getMinHeight();

    int getMaxHeight();

    NativeBlockState getBlockData(int x, int y, int z);

    ChunkData getChunkData();
}
