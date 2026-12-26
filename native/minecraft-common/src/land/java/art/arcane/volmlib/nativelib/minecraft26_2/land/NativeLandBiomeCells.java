package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

import java.util.Map;
import java.util.stream.Stream;

/** The biome of any cell of four blocks of a land. */
final class NativeLandBiomeCells {
    private final NativeLandPolicy<?> policy;
    private final int land;
    private final Map<String, Holder<Biome>> known;
    private final Holder<Biome> none;
    private final boolean walled;

    NativeLandBiomeCells(NativeLandPolicy<?> policy, int land, Registry<Biome> biomes, boolean walled) {
        this.policy = policy;
        this.land = land;
        this.known = NativeLandBiomes.known(policy.lands().get(land), biomes);
        this.none = NativeLandBiomes.none(biomes);
        this.walled = walled;
    }

    Stream<Holder<Biome>> possible() {
        return known.values().stream();
    }

    Holder<Biome> at(int cellX, int cellY, int cellZ) {
        int x = cellX << 2;
        int z = cellZ << 2;
        return walled && policy.owner(x, z) != land ? none : known.getOrDefault(policy.biome(land, x, cellY << 2, z), none);
    }
}
