package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeBiomeCells;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativePrivateChunk;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeReplacedGround;
import art.arcane.volmlib.nativelib.terrain.BukkitTerrainBuffer;
import art.arcane.volmlib.nativelib.terrain.NativeTerrainAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.bukkit.generator.ChunkGenerator.ChunkData;

import java.util.function.Supplier;

final class NativeBukkitGround extends NativeReplacedGround implements NativeTerrainAccess.ReplacedGround {
    private static final int SECTION_CELLS = 16 * 16 * 16;

    private final ServerLevel level;
    private final ChunkPos position;
    private final Supplier<BukkitTerrainBuffer> terrain;

    NativeBukkitGround(ServerLevel level, ChunkPos position, Supplier<BukkitTerrainBuffer> terrain) {
        this.level = level;
        this.position = position;
        this.terrain = terrain;
    }

    @Override
    protected NativeBiomeCells createCells() {
        return NativeChunkGenerator.of(level).replacedBiomes(position);
    }

    /** Does at once what the game does in two stages: biomes from noise, then one for every block. */
    @Override
    protected ChunkAccess createBiomes(NativeBiomeCells.Source cells) {
        NativePrivateChunk chunk = new NativePrivateChunk(level, position, null);
        chunk.fillBiomes(new CachedChunkBiomeResolver(chunk, cells::at,
                BiomeManager.obfuscateSeed(level.getChunkSource().randomState().seed())));
        return chunk;
    }

    @Override
    protected ChunkAccess createTerrain(ChunkAccess biomes) {
        NativePrivateChunk chunk = NativePrivateChunk.copyOf(level, biomes);
        ChunkData blocks = terrain.get().getChunkData();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            int baseY = level.getMinY() + (index << 4);
            for (int cell = 0; cell < SECTION_CELLS; cell++) {
                int x = cell & 15;
                int z = cell >> 4 & 15;
                int y = cell >> 8;
                BlockState state = ((CraftBlockData) blocks.getBlockData(x, baseY + y, z)).getState();
                if (state != air) {
                    section.setBlockState(x, y, z, state, false);
                }
            }
        }
        NativeChunkGenerator.of(level).primeDecorationHeightmaps(chunk);
        return chunk;
    }
}
