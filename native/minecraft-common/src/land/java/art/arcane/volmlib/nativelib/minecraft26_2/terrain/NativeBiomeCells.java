package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;

/** The biomes of one chunk as its noise gives them, one for every cell of four blocks. */
public final class NativeBiomeCells {
    private static final int CELLS = 4;

    private final List<Holder<Biome>> biomes;
    private final int minimum;
    private final int height;

    @FunctionalInterface
    public interface Source {
        Holder<Biome> at(int quartX, int quartY, int quartZ);
    }

    public NativeBiomeCells(LevelHeightAccessor level, ChunkPos position, Source source) {
        int firstX = QuartPos.fromBlock(position.getMinBlockX());
        int firstZ = QuartPos.fromBlock(position.getMinBlockZ());
        minimum = QuartPos.fromBlock(level.getMinY());
        height = QuartPos.fromBlock(level.getHeight());
        biomes = new ArrayList<>(CELLS * CELLS * height);
        for (int x = 0; x < CELLS; x++) {
            for (int z = 0; z < CELLS; z++) {
                for (int y = 0; y < height; y++) {
                    biomes.add(source.at(firstX + x, minimum + y, firstZ + z));
                }
            }
        }
    }

    /** Above and below the chunk the game goes on with the last cell, it never asks the noise there. */
    Holder<Biome> at(int quartX, int quartY, int quartZ) {
        int column = (quartX & CELLS - 1) * CELLS + (quartZ & CELLS - 1);
        return biomes.get(column * height + Math.clamp(quartY - minimum, 0, height - 1));
    }
}
