package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeBiomeCells;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import java.util.function.Function;

public final class NativeBiomeResolver {
    private final Function<Climate.Sampler, NoiseBiomeResolver> resolvers;

    public NativeBiomeResolver(Function<Climate.Sampler, NoiseBiomeResolver> resolvers) {
        this.resolvers = resolvers;
    }

    NativeBiomeCells cells(ServerLevel level, ChunkPos position) {
        return new NativeBiomeCells(level, position, resolvers.apply(level.getChunkSource().randomState()
                .createClimateSampler(SamplerContext.builder().enableCaches().build()))::getNoiseBiome);
    }

    /** Does at once what the game does in two stages: biomes from noise, then one for every block. */
    static void fill(ChunkAccess chunk, ServerLevel level, NativeBiomeCells.Source cells) {
        chunk.fillBiomes(new CachedChunkBiomeResolver(chunk, cells::at,
                BiomeManager.obfuscateSeed(level.getChunkSource().randomState().seed())));
    }
}
