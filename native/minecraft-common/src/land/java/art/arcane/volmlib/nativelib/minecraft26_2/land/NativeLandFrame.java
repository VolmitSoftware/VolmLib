package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;

/** The ground that the features of one chunk belong to, which is a land or Iris' own, with its heights and biomes. */
final class NativeLandFrame {
    /** The owner of a column that Iris makes. */
    static final int IRIS = -1;
    private static final int REACH = 2;
    private static final int WIDTH = REACH * 2 + 1;
    private static final int KNOWN = 1 << 16;

    private final WorldGenLevel world;
    private final NativeLandPolicy<?> policy;
    private final NativeLandPolicy.Land land;
    private final NativeLandBiomes biomes;
    private final Holder<Biome> none;
    private final int firstChunkX;
    private final int firstChunkZ;
    private final int[] owned = new int[WIDTH * WIDTH];
    private final BlockPos corner;

    private NativeLandFrame(WorldGenLevel world, NativeLandPolicy<?> policy, NativeLandPolicy.Land land, NativeLandBiomes biomes,
                            Holder<Biome> none, int centerX, int centerZ) {
        this.world = world;
        this.policy = policy;
        this.land = land;
        this.biomes = biomes;
        this.none = none;
        this.firstChunkX = centerX - REACH;
        this.firstChunkZ = centerZ - REACH;
        this.corner = new BlockPos(centerX << 4, minimumY(), centerZ << 4);
    }

    static NativeLandFrame ofLand(WorldGenLevel world, NativeLandPolicy<?> policy, NativeLandPolicy.Land land, NativeLandBiomes biomes,
                                  Holder<Biome> none, int centerX, int centerZ) {
        return new NativeLandFrame(world, policy, land, biomes, none, centerX, centerZ);
    }

    static NativeLandFrame ofIris(WorldGenLevel world, NativeLandPolicy<?> policy, Holder<Biome> none, int centerX, int centerZ) {
        return new NativeLandFrame(world, policy, null, null, none, centerX, centerZ);
    }

    WorldGenLevel world() {
        return world;
    }

    int minimumY() {
        return land == null ? world.getMinY() : land.minimumY();
    }

    int height() {
        return land == null ? world.getHeight() : land.height();
    }

    int seaLevel() {
        return land == null ? world.getSeaLevel() : land.seaLevel();
    }

    boolean owns(int x, int z) {
        int cell = 1 << ((x >> 2 & 3) << 2 | z >> 2 & 3);
        return (owned(x >> 4, z >> 4) & cell) != 0;
    }

    private int owned(int chunkX, int chunkZ) {
        int x = chunkX - firstChunkX;
        int z = chunkZ - firstChunkZ;
        if (x < 0 || x >= WIDTH || z < 0 || z >= WIDTH) {
            return cells(chunkX, chunkZ);
        }
        int cells = owned[z * WIDTH + x];
        if (cells == 0) {
            cells = cells(chunkX, chunkZ);
            owned[z * WIDTH + x] = cells;
        }
        return cells;
    }

    private int cells(int chunkX, int chunkZ) {
        int owner = land == null ? IRIS : land.id();
        int cells = KNOWN;
        for (int cell = 0; cell < 16; cell++) {
            if (policy.owner((chunkX << 4) + (cell >> 2 << 2), (chunkZ << 4) + ((cell & 3) << 2)) == owner) {
                cells |= 1 << cell;
            }
        }
        return cells;
    }

    int worldY(int x, int y, int z) {
        return land == null ? y : owns(x, z) ? policy.worldY(x, y, z) : y + land.offset();
    }

    int ownY(int x, int worldY, int z) {
        return land == null ? worldY : owns(x, z) ? policy.landY(x, worldY, z) : worldY - land.offset();
    }

    /** Where the search for every place starts, and where a feature for the whole chunk stays. */
    BlockPos corner() {
        return corner;
    }

    boolean isCorner(BlockPos position) {
        return position.equals(corner);
    }

    /** Columns of another owner have no biome, so nothing starts there. The corner stands for the first own column. */
    Holder<Biome> biome(BlockPos position) {
        BlockPos place = isCorner(position) ? firstOwn() : position;
        return !owns(place.getX(), place.getZ()) ? none : land == null ? world.getBiome(place) : biomes.at(place);
    }

    /** The corner itself in a chunk that has no own column. */
    private BlockPos firstOwn() {
        int cell = Integer.numberOfTrailingZeros(owned(corner.getX() >> 4, corner.getZ() >> 4)) & 15;
        return corner.offset(cell >> 2 << 2, 0, (cell & 3) << 2);
    }

    Holder<Biome> cell(int cellX, int cellY, int cellZ) {
        return land == null || !owns(cellX << 2, cellZ << 2) ? biome(new BlockPos((cellX << 2) + 2, (cellY << 2) + 2, (cellZ << 2) + 2))
                : biomes.cell(cellX, cellY, cellZ);
    }
}
