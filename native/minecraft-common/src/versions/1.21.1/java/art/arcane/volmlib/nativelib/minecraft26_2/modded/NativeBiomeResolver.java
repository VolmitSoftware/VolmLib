package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeBiomeCells;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.function.Function;

public final class NativeBiomeResolver {
    private final Function<Climate.Sampler, BiomeResolver> resolvers;

    public NativeBiomeResolver(Function<Climate.Sampler, BiomeResolver> resolvers) {
        this.resolvers = resolvers;
    }

    NativeBiomeCells cells(ServerLevel level, ChunkPos position) {
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        BiomeResolver resolver = resolvers.apply(sampler);
        return new NativeBiomeCells(level, position,
                (quartX, quartY, quartZ) -> resolver.getNoiseBiome(quartX, quartY, quartZ, sampler));
    }

    static void fill(ChunkAccess chunk, ServerLevel level, NativeBiomeCells.Source cells) {
        chunk.fillBiomesFromNoise((quartX, quartY, quartZ, sampler) -> cells.at(quartX, quartY, quartZ), Climate.empty());
    }
}
