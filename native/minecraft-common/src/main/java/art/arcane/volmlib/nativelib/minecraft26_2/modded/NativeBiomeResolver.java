package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import java.util.function.Function;

public final class NativeBiomeResolver {
    private final Function<Climate.Sampler, NoiseBiomeResolver> resolvers;

    public NativeBiomeResolver(Function<Climate.Sampler, NoiseBiomeResolver> resolvers) {
        this.resolvers = resolvers;
    }

    void fill(LevelChunk chunk, ServerLevel level) {
        RandomState randomState = level.getChunkSource().randomState();
        NoiseBiomeResolver resolver = resolvers.apply(randomState
                .createClimateSampler(SamplerContext.builder().enableCaches().build()));
        chunk.fillBiomes(new CachedChunkBiomeResolver(chunk, resolver, BiomeManager.obfuscateSeed(randomState.seed())));
    }
}
