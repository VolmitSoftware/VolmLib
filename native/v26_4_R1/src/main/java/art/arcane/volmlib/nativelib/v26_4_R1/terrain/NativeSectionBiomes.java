package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

import java.util.ArrayList;
import java.util.List;

/** Moves the biomes of whole sections. Paper takes a section that reads them from a packet for one of a client. */
final class NativeSectionBiomes {
    private NativeSectionBiomes() {
    }

    static void copy(ChunkAccess from, ChunkAccess to) {
        for (int index = 0; index < to.getSectionsCount(); index++) {
            put(to.getSection(index), from.getSection(index).getBiomes());
        }
    }

    /** Gives the work that puts the biomes of now back. */
    static Runnable remember(ChunkAccess chunk) {
        List<PalettedContainerRO<Holder<Biome>>> biomes = new ArrayList<>();
        for (LevelChunkSection section : chunk.getSections()) {
            biomes.add(section.getBiomes());
        }
        return () -> {
            for (int index = 0; index < biomes.size(); index++) {
                put(chunk.getSection(index), biomes.get(index));
            }
        };
    }

    /** The section gets a container of its own, so the old one stays as it was. */
    private static void put(LevelChunkSection section, PalettedContainerRO<Holder<Biome>> biomes) {
        section.fillBiome(new BiomeResolver() {
            @Override
            public Holder<Biome> getBiome(int x, int y, int z) {
                return biomes.get(x, y, z);
            }

            @Override
            public PalettedContainer<Holder<Biome>> fillSection(PalettedContainerRO<Holder<Biome>> replaced, int minX, int minY, int minZ) {
                return biomes.copy();
            }
        }, 0, 0, 0);
    }
}
