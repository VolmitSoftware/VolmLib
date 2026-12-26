package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.List;

/** Makes the structures of a chunk as the game does. */
public final class NativeLandPlacement {
    private NativeLandPlacement() {
    }

    /** Whether the biomes let a structure start in a chunk. */
    public static boolean canStart(ServerLevel level, ChunkGenerator generator, ChunkGeneratorStructureState places,
                                   NativeLandPolicy.Land land, ChunkPos chunk, Structure structure) {
        Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(),
                places.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED), places.randomState(), level.getServer().getStructureTemplateManager(), places.getLevelSeed(), chunk,
                LevelHeightAccessor.create(land.minimumY(), land.height()), structure.biomes()::contains);
        return structure.findValidGenerationPoint(context).isPresent();
    }

    /** What starts in a chunk, in land Y. */
    public static List<StructureStart> starts(ServerLevel level, ChunkGenerator generator, ChunkGeneratorStructureState places,
                                              NativeLandPolicy.Land land, ChunkPos chunk) {
        List<StructureStart> starts = new ArrayList<>();
        for (Holder<StructureSet> set : places.possibleStructureSets()) {
            if (!set.value().placement().isStructureChunk(places, chunk.x(), chunk.z())) {
                continue;
            }
            StructureStart start = pick(set.value().structures(), level, generator, places, land, chunk);
            if (start != null) {
                starts.add(start);
            }
        }
        return starts;
    }

    /** The first of a set that can stand in the chunk, drawn by weight, or null. */
    private static StructureStart pick(List<StructureSet.StructureSelectionEntry> structures, ServerLevel level, ChunkGenerator generator,
                                       ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk) {
        if (structures.size() == 1) {
            return start(structures.getFirst().structure(), level, generator, places, land, chunk);
        }
        List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(structures);
        int total = left.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(places.getLevelSeed(), chunk.x(), chunk.z());
        while (!left.isEmpty()) {
            int choice = random.nextInt(total);
            int index = 0;
            while ((choice -= left.get(index).weight()) >= 0) {
                index++;
            }
            StructureSet.StructureSelectionEntry selected = left.remove(index);
            StructureStart start = start(selected.structure(), level, generator, places, land, chunk);
            if (start != null) {
                return start;
            }
            total -= selected.weight();
        }
        return null;
    }

    private static StructureStart start(Holder<Structure> structure, ServerLevel level, ChunkGenerator generator,
                                        ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk) {
        HolderSet<Biome> biomes = structure.value().biomes();
        StructureStart start = structure.value().generate(structure, ResourceKey.create(Registries.DIMENSION, Identifier.parse(land.dimension())),
                level.registryAccess(), generator, generator.getBiomeSource(), places.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED),
                places.randomState(), level.getServer().getStructureTemplateManager(), places.getLevelSeed(), chunk, 0, LevelHeightAccessor.create(land.minimumY(), land.height()), biomes::contains);
        return start.isValid() ? start : null;
    }
}
