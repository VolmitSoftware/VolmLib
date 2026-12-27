package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.core.QuartPos;
import net.minecraft.world.level.chunk.ChunkAccess;

/** The new terrain of one chunk, before structures and features. Its blocks are only made once something looks at them. */
public abstract class NativeReplacedGround {
    private static final int SIDE = 3;

    private NativeBiomeCells cells;
    private ChunkAccess biomes;
    private ChunkAccess terrain;

    protected abstract NativeBiomeCells createCells();

    /** @param cells those of the chunk and of the ones beside it, which reach into its blocks at the border */
    protected abstract ChunkAccess createBiomes(NativeBiomeCells.Source cells);

    /** Gives a chunk of its own, with the heights that features read. */
    protected abstract ChunkAccess createTerrain(ChunkAccess biomes);

    private NativeBiomeCells cells(NativeFeatureReplay.Surroundings surroundings, int chunkX, int chunkZ) {
        if (cells == null) {
            surroundings.within(chunkX, chunkZ, () -> cells = createCells());
        }
        return cells;
    }

    public final ChunkAccess biomes(NativeFeatureReplay.Surroundings surroundings, int chunkX, int chunkZ) {
        if (biomes == null) {
            NativeBiomeCells[] near = new NativeBiomeCells[SIDE * SIDE];
            biomes = createBiomes((quartX, quartY, quartZ) -> {
                int x = QuartPos.toSection(quartX);
                int z = QuartPos.toSection(quartZ);
                int index = (x - chunkX + 1) * SIDE + z - chunkZ + 1;
                if (near[index] == null) {
                    near[index] = surroundings.ground(x, z).cells(surroundings, x, z);
                }
                return near[index].at(quartX, quartY, quartZ);
            });
        }
        return biomes;
    }

    public final ChunkAccess terrain(NativeFeatureReplay.Surroundings surroundings, int chunkX, int chunkZ) {
        if (terrain == null) {
            ChunkAccess ownBiomes = biomes(surroundings, chunkX, chunkZ);
            surroundings.within(chunkX, chunkZ, () -> terrain = createTerrain(ownBiomes));
        }
        return terrain;
    }
}
