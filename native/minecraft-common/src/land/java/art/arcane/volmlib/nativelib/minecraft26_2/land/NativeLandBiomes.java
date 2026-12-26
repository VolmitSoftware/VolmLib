package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;

import java.util.LinkedHashMap;
import java.util.Map;

/** The biomes of a land around one chunk, blended between its cells as the game does it at the land's own heights. */
final class NativeLandBiomes {
    private static final int CELL = 4;
    private static final int CHUNKS = 3;

    private final NativeLandPolicy<?> policy;
    private final NativeLandPolicy.Land land;
    private final Map<String, Holder<Biome>> known;
    private final Holder<Biome> none;
    private final BiomeManager blended;
    private final int firstChunkX;
    private final int firstChunkZ;
    private final String[][] chunks = new String[CHUNKS * CHUNKS][];

    NativeLandBiomes(NativeLandPolicy<?> policy, NativeLandPolicy.Land land, Map<String, Holder<Biome>> known, Holder<Biome> none,
                     long seed, int centerX, int centerZ) {
        this.policy = policy;
        this.land = land;
        this.known = known;
        this.none = none;
        this.blended = new BiomeManager(this::cell, BiomeManager.obfuscateSeed(seed));
        this.firstChunkX = centerX - 1;
        this.firstChunkZ = centerZ - 1;
    }

    /** The biomes that the server knows, in the order of the land's own dimension. */
    static Map<String, Holder<Biome>> known(NativeLandPolicy.Land land, Registry<Biome> biomes) {
        Map<String, Holder<Biome>> known = new LinkedHashMap<>();
        for (String biome : land.biomes()) {
            biomes.get(Identifier.parse(biome)).ifPresent(holder -> known.put(biome, holder));
        }
        return known;
    }

    static Holder<Biome> none(Registry<Biome> biomes) {
        return biomes.getOrThrow(Biomes.THE_VOID);
    }

    Holder<Biome> at(BlockPos position) {
        return blended.getBiome(position);
    }

    Holder<Biome> cell(int cellX, int cellY, int cellZ) {
        int level = Math.clamp(cellY - Math.floorDiv(land.minimumY(), CELL), 0, land.height() / CELL - 1);
        int x = (cellX >> 2) - firstChunkX;
        int z = (cellZ >> 2) - firstChunkZ;
        String biome;
        if (x < 0 || x >= CHUNKS || z < 0 || z >= CHUNKS) {
            biome = policy.biome(land.id(), cellX * CELL, land.minimumY() + level * CELL, cellZ * CELL);
        } else {
            String[] cells = chunks[z * CHUNKS + x];
            if (cells == null) {
                cells = policy.cells(land.id(), firstChunkX + x, firstChunkZ + z);
                chunks[z * CHUNKS + x] = cells;
            }
            biome = cells[(level * CELL + (cellZ & 3)) * CELL + (cellX & 3)];
        }
        return known.getOrDefault(biome, none);
    }
}
