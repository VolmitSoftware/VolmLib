package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeBiomeCells;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import java.util.function.Function;

public final class NativeBiomeResolver {
    private final Function<Climate.Sampler, BiomeResolver> resolvers;

    public NativeBiomeResolver(Function<Climate.Sampler, BiomeResolver> resolvers) {
        this.resolvers = resolvers;
    }

    NativeBiomeCells cells(ServerLevel level, ChunkPos position) {
        return new NativeBiomeCells(level, position, resolvers.apply(level.getChunkSource().randomState()
                .createClimateSampler(SamplerContext.builder().enableCaches().build()))::getNoiseBiome);
    }

    static void fill(ChunkAccess chunk, ServerLevel level, NativeBiomeCells.Source cells) {
        chunk.fillBiomesFromNoise(cells::at);
    }
}
