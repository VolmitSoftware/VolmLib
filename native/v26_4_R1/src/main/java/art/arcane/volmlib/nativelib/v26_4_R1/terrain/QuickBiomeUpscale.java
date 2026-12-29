package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBiomeSourcePolicy;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * Gives every block of a chunk the biome that the game's own upscaling gives it.
 *
 * <p>The game measures the distance of each block to the eight shifted corners of its cell. A
 * corner adds one squared term per axis, and a cell has four block offsets per axis, so this
 * works out those terms once per cell and adds them per block. The sums are added in the game's
 * order, and blocks are written in the game's order, so the stored biomes are the same.
 */
final class QuickBiomeUpscale implements BiomeResolver {
    private static final int SIZE = 6;
    private static final int CORNERS = 8;
    private static final int OFFSETS = 4;
    private static final int TERMS = 3 * OFFSETS;

    /** Worker-local buffers. No world or biome holders are retained between fills. */
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private final Holder<Biome>[] noiseBiomes;
    private final int[] offsets;
    private final byte[] choices;
    private final long zoomSeed;
    private final int ySize;
    private final int minQuartX;
    private final int minQuartY;
    private final int minQuartZ;
    private final double[] squares = new double[CORNERS * TERMS];
    @SuppressWarnings("unchecked")
    private final Holder<Biome>[] corners = new Holder[CORNERS];
    @SuppressWarnings("unchecked")
    private final Holder<Biome>[] seen = new Holder[SIZE * SIZE * SIZE];

    /** Fills the biomes of every section of the chunk. */
    static void fill(ChunkAccess chunk, NoiseBiomeResolver noise, long biomeZoomSeed, NativeBiomeSourcePolicy<?> policy) {
        Scratch scratch = SCRATCH.get();
        // A fill that starts inside another one on the same thread takes arrays of its own.
        Scratch own = scratch.busy ? new Scratch() : scratch;
        own.busy = true;
        try {
            chunk.fillBiomes(new QuickBiomeUpscale(chunk, noise, biomeZoomSeed, own, policy));
        } finally {
            if (own.biomes != null) java.util.Arrays.fill(own.biomes, null);
            own.busy = false;
        }
    }

    private QuickBiomeUpscale(ChunkAccess chunk, NoiseBiomeResolver noise, long biomeZoomSeed, Scratch scratch, NativeBiomeSourcePolicy<?> policy) {
        minQuartX = QuartPos.fromSection(chunk.getPos().x()) - 1;
        minQuartY = QuartPos.fromSection(chunk.getMinSectionY()) - 1;
        minQuartZ = QuartPos.fromSection(chunk.getPos().z()) - 1;
        ySize = chunk.getSectionsCount() * 4 + 2;
        scratch.size(SIZE * ySize * SIZE);
        noiseBiomes = scratch.biomes;
        offsets = scratch.offsets;
        zoomSeed = biomeZoomSeed;
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                for (int y = 0; y < ySize; y++) {
                    int index = index(x, y, z);
                    int quartX = minQuartX + x;
                    int quartY = minQuartY + y;
                    int quartZ = minQuartZ + z;
                    noiseBiomes[index] = noise.getNoiseBiome(quartX, quartY, quartZ);
                }
            }
        }

        // A cell split by two sections still has just one set of eight corners.
        int count = 0;
        for (int x = 0; x < SIZE - 1; x++) {
            for (int z = 0; z < SIZE - 1; z++) {
                for (int y = 0; y < ySize - 1; y++) {
                    int base = index(x, y, z);
                    if (uniform(base)) {
                        offsets[base] = -1;
                    } else {
                        offsets[base] = count * 64;
                        scratch.cells[count * 3] = minQuartX + x;
                        scratch.cells[count * 3 + 1] = minQuartY + y;
                        scratch.cells[count * 3 + 2] = minQuartZ + z;
                        count++;
                    }
                }
            }
        }
        choices = count >= 64 && policy != null && policy.selectBiomeCorners(zoomSeed, scratch.cells, count, scratch.choices)
                ? scratch.choices : null;
    }

    private static long fiddleSeed(long seed, int x, int y, int z) {
        long mixed = LinearCongruentialGenerator.next(seed, x);
        mixed = LinearCongruentialGenerator.next(mixed, y);
        mixed = LinearCongruentialGenerator.next(mixed, z);
        mixed = LinearCongruentialGenerator.next(mixed, x);
        mixed = LinearCongruentialGenerator.next(mixed, y);
        return LinearCongruentialGenerator.next(mixed, z);
    }

    private static double fiddle(long seed) {
        double uniform = Math.floorMod(seed >> 24, 1024) / 1024.0;
        return (uniform - 0.5) * 0.9;
    }

    private int index(int quartX, int quartY, int quartZ) {
        return (quartX * SIZE + quartZ) * ySize + quartY;
    }

    @Override
    public PalettedContainer<Holder<Biome>> fillSection(PalettedContainerRO<Holder<Biome>> biomes, int minX, int minY, int minZ) {
        int quartY = QuartPos.fromBlock(minY) - minQuartY;
        int count = possibleBiomes(quartY);
        PalettedContainer<Holder<Biome>> filled = biomes.recreate(noiseBiomes[index(1, quartY, 1)], Mth.ceillog2(count));
        if (count > 1) {
            upscale(filled, quartY - 1, noiseBiomes[index(1, quartY, 1)]);
        }
        return filled;
    }

    private int possibleBiomes(int quartY) {
        int count = 0;
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                int column = index(x, quartY - 1, z);
                for (int y = 0; y < SIZE; y++) {
                    Holder<Biome> biome = noiseBiomes[column + y];
                    boolean known = false;
                    for (int at = 0; at < count; at++) {
                        if (seen[at].equals(biome)) {
                            known = true;
                            break;
                        }
                    }
                    if (!known) {
                        seen[count++] = biome;
                    }
                }
            }
        }
        java.util.Arrays.fill(seen, 0, count, null);
        return count;
    }

    private void upscale(PalettedContainer<Holder<Biome>> filled, int belowY, Holder<Biome> initial) {
        for (int quartX = 0; quartX < 5; quartX++) {
            int fromX = cellStart(quartX);
            int toX = cellEnd(quartX);
            for (int quartZ = 0; quartZ < 5; quartZ++) {
                int fromZ = cellStart(quartZ);
                int toZ = cellEnd(quartZ);
                for (int quartY = 0; quartY < 5; quartY++) {
                    int fromY = cellStart(quartY);
                    int toY = cellEnd(quartY);
                    int base = index(quartX, belowY + quartY, quartZ);
                    if (offsets[base] < 0) {
                        if (noiseBiomes[base] != initial) {
                            filled.fillUnchecked(fromX, fromY, fromZ, toX, toY, toZ, noiseBiomes[base]);
                        }
                    } else {
                        nearest(filled, base, fromX, fromY, fromZ, toX, toY, toZ, initial);
                    }
                }
            }
        }
    }

    private static int cellStart(int quart) {
        return Math.max(QuartPos.toBlock(quart) - 2, 0);
    }

    private static int cellEnd(int quart) {
        return Math.min(QuartPos.toBlock(quart) + 2, 16) - 1;
    }

    /** The index of a corner of the cell whose lowest corner is at {@code base}: bit 4 is x, bit 2 is y, bit 1 is z. */
    private int corner(int base, int corner) {
        return base + (corner >> 2 & 1) * SIZE * ySize + (corner >> 1 & 1) + (corner & 1) * ySize;
    }

    private boolean uniform(int base) {
        Holder<Biome> first = noiseBiomes[base];
        return first.equals(noiseBiomes[corner(base, 1)])
                && first.equals(noiseBiomes[corner(base, 2)])
                && first.equals(noiseBiomes[corner(base, 3)])
                && first.equals(noiseBiomes[corner(base, 4)])
                && first.equals(noiseBiomes[corner(base, 5)])
                && first.equals(noiseBiomes[corner(base, 6)])
                && first.equals(noiseBiomes[corner(base, 7)]);
    }

    private void nearest(PalettedContainer<Holder<Biome>> filled, int base, int fromX, int fromY, int fromZ,
                         int toX, int toY, int toZ, Holder<Biome> initial) {
        for (int c = 0; c < CORNERS; c++) corners[c] = noiseBiomes[corner(base, c)];
        boolean prepared = false;
        for (int x = fromX; x <= toX; x++) {
            int dx = x + 2 & 3;
            for (int z = fromZ; z <= toZ; z++) {
                int dz = z + 2 & 3;
                int row = offsets[base] + dx * 16 + dz * 4;
                for (int y = fromY; y <= toY; y++) {
                    int dy = y + 2 & 3;
                    int choice = choices == null ? 8 : choices[row + dy] & 255;
                    if (choice >= 8) {
                        if (!prepared) {
                            prepare(base);
                            prepared = true;
                        }
                        choice = closest(dx, dy, dz);
                    }
                    if (corners[choice] != initial) filled.setUnchecked(x, y, z, corners[choice]);
                }
            }
        }
    }

    private void prepare(int base) {
        for (int c = 0; c < CORNERS; c++) {
            int index = corner(base, c);
            long seed = fiddleSeed(zoomSeed, minQuartX + index / (SIZE * ySize),
                    minQuartY + index % ySize, minQuartZ + index / ySize % SIZE);
            int at = c * TERMS;
            for (int axis = 0; axis < 3; axis++) {
                double shift = fiddle(seed);
                int high = c >> (2 - axis) & 1;
                for (int i = 0; i < OFFSETS; i++) squares[at++] = Mth.square((i * 0.25 - high) + shift);
                seed = LinearCongruentialGenerator.next(seed, zoomSeed);
            }
        }
    }

    private int closest(int dx, int dy, int dz) {
        double least = Double.POSITIVE_INFINITY;
        int closest = 0;
        for (int c = 0; c < CORNERS; c++) {
            int at = c * TERMS;
            double distance = squares[at + dx] + squares[at + OFFSETS + dy] + squares[at + 2 * OFFSETS + dz];
            if (least > distance) {
                closest = c;
                least = distance;
            }
        }
        return closest;
    }

    @Override
    public Holder<Biome> getBiome(int x, int y, int z) {
        x -= 2;
        y -= 2;
        z -= 2;
        int base = index((x >> 2) - minQuartX, (y >> 2) - minQuartY, (z >> 2) - minQuartZ);
        prepare(base);
        return noiseBiomes[corner(base, closest(x & 3, y & 3, z & 3))];
    }

    private static final class Scratch {
        private Holder<Biome>[] biomes;
        private int[] offsets;
        private int[] cells;
        private byte[] choices;
        private boolean busy;

        @SuppressWarnings("unchecked")
        private void size(int corners) {
            if (biomes == null || biomes.length != corners) {
                biomes = new Holder[corners];
                offsets = new int[corners];
                int capacity = (SIZE - 1) * (SIZE - 1) * (corners / (SIZE * SIZE) - 1);
                cells = new int[capacity * 3];
                choices = new byte[capacity * 64];
            }
        }
    }
}
