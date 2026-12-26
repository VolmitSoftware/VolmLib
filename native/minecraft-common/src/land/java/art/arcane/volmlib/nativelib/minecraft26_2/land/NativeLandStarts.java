package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.List;

/** How this version of the game places and makes structures. */
public interface NativeLandStarts {
    RegistryAccess registryAccess();

    /** Where the structures of a dimension with the generator's biomes stand, by the rules of the datapacks alone. */
    ChunkGeneratorStructureState places(ChunkGenerator generator);

    /** What starts in a chunk, in land Y. */
    List<StructureStart> starts(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk);

    /** Whether the place and the biome let a structure start in a chunk. The game asks the same before it makes one. */
    boolean canStart(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk, Structure structure);

    /** Whether the game can hold a start. Warns once for each structure with one that is too large. */
    boolean fits(StructureStart start);

    /** Moves a piece with everything that belongs to it. */
    void move(StructurePiece piece, int blocks);
}
