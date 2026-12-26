package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;

import java.util.stream.Stream;

/** The biomes of a land at its own heights. */
final class NativeLandBiomeSource extends BiomeSource {
    private final NativeLandBiomeCells cells;

    /** @param walled whether columns of another owner answer {@code minecraft:the_void} */
    NativeLandBiomeSource(NativeLandPolicy<?> policy, int land, Registry<Biome> biomes, boolean walled) {
        this.cells = new NativeLandBiomeCells(policy, land, biomes, walled);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        throw new UnsupportedOperationException("The biomes of a land are not saved");
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return cells.possible();
    }

    @Override
    public NoiseBiomeResolver createResolver(Climate.Sampler sampler) {
        return cells::at;
    }
}
