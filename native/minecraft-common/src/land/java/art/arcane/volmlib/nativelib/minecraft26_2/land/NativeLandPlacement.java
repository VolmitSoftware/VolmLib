package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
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
            StructureStart start = set.value().tryGenerateStartInChunk(generator, level.registryAccess(), places, chunk,
                    LevelHeightAccessor.create(land.minimumY(), land.height()), level.getServer().getStructureTemplateManager(),
                    ResourceKey.create(Registries.DIMENSION, Identifier.parse(land.dimension())),
                    places.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED));
            if (start != null) {
                starts.add(start);
            }
        }
        return starts;
    }
}
