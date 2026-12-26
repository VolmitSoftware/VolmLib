package art.arcane.volmlib.nativelib.terrain.land;

import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;

import java.util.List;
import java.util.Set;

/**
 * What the game's side has to know about the land of other dimensions in a world of Iris. World Y is a height in that
 * world and land Y one in the files of the land's own dimension.
 */
public interface NativeLandPolicy<D> {
    /** Null while the world shows no such land. No other method may be called then. */
    D dimension();

    int runtimeId();

    List<Land> lands();

    /** The ids that own a column of the chunk, empty for nearly every chunk. */
    int[] lands(int chunkX, int chunkZ);

    /** {@link Land#id}, or -1 for a column of Iris. */
    int owner(int blockX, int blockZ);

    /** The same as {@link #owner} for places far apart. It remembers nothing around them. */
    int single(int blockX, int blockZ);

    /** Whether a column does not lie as in the land's own dimension, because the land bends or ends there. Never waits for a chunk. */
    boolean isBent(int land, int blockX, int blockZ);

    int worldY(int blockX, int landY, int blockZ);

    int landY(int blockX, int worldY, int blockZ);

    /** The world Y of a block of a land's structure. Beyond the border it stands on the ground that is there. */
    int structureY(int land, int blockX, int landY, int blockZ);

    /** The first free land Y above the highest block of the bare land, as {@code getBaseHeight} gives it. */
    int baseSurface(int land, int blockX, int blockZ);

    /** The first free land Y above the highest solid block of the bare land. */
    int baseFloor(int land, int blockX, int blockZ);

    /** The states of the bare land from its bottom upwards, as {@code getBaseColumn} gives them. */
    String[] baseColumn(int land, int blockX, int blockZ);

    String biome(int land, int blockX, int landY, int blockZ);

    /** Every biome of the chunk's cells. */
    Set<String> biomes(int land, int chunkX, int chunkZ);

    /** The biomes of the chunk's cells of four blocks at {@code (cellY * 4 + cellZ) * 4 + cellX}, from the land's bottom. */
    String[] cells(int land, int chunkX, int chunkZ);

    /** What features leave alone in this world and who hears of their changes. Its control and biomes speak of Iris' own ground. */
    NativeImportedFeaturePolicy<D> features();

    /** Installed before the first chunk is made. */
    void beards(Beards beards);

    void error(String message, Throwable cause);

    /**
     * @param biomes         in the order of the dimension's own biome source, which feature seeds depend on
     * @param minimumY       the bottom of the dimension, as its type has it
     * @param groundMinimumY the bottom of what the dimension's generator fills, which can be less than the whole dimension
     * @param seaLevel       the first land Y above the sea
     * @param offset         how far the whole land moves up
     */
    record Land(int id, String dimension, List<String> biomes, int minimumY, int height, int groundMinimumY, int groundHeight, int seaLevel, int offset) {
        public Land {
            biomes = List.copyOf(biomes);
        }
    }

    /** Names what structures do to the ground of a land chunk, null for nothing. Asks only bare columns and biomes. */
    interface Beards {
        Beard of(int land, int chunkX, int chunkZ);
    }

    /** Heights are land Y. */
    record Beard(List<Piece> pieces, List<Junction> junctions) {
        public Beard {
            pieces = List.copyOf(pieces);
            junctions = List.copyOf(junctions);
        }
    }

    /** @param adjustment the {@code terrain_adaptation} of the structure, such as beard_thin */
    record Piece(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, String adjustment, int groundDelta) {
    }

    record Junction(int x, int groundY, int z) {
    }
}
