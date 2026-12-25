package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.serialization.Encoder;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

public final class NativeLandGame implements LandGame {
    @Override
    public LandFormat format() {
        PackFormat format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
        return new LandFormat(format.major(), format.minor());
    }

    @Override
    public List<RegistryDataLoader.RegistryData<?>> registries() {
        return RegistryDataLoader.WORLD_REGISTRIES;
    }

    @Override
    public Encoder<Object> partEncoder(Object node) {
        return switch (node) {
            case MaterialRule rule -> MaterialRule.DIRECT_CODEC.comap(MaterialRule.class::cast);
            case MaterialCondition condition -> MaterialCondition.DIRECT_CODEC.comap(MaterialCondition.class::cast);
            case DensityFunction density -> DensityFunctions.DIRECT_CODEC.comap(DensityFunction.class::cast);
            default -> null;
        };
    }

    @Override
    public Object substitute(Object node) {
        return switch (node) {
            case MaterialRule rule -> new SequenceRule(List.of());
            case DensityFunction density -> DensityFunctions.zero();
            default -> null;
        };
    }

    @Override
    public Object rule(NoiseGeneratorSettings settings) {
        Holder<MaterialRule> rule = settings.materialRule();
        return rule.unwrapKey().isPresent() ? new MaterialRule.HolderHolder(rule) : rule.value();
    }

    @Override
    public String ruleField() {
        return "material_rule";
    }

    @Override
    public <T> Stream<TagKey<T>> tags(Registry<T> registry) {
        return registry.listTagIds();
    }

    @Override
    public JsonElement carvers(Biome biome, Function<Holder<?>, String> key) {
        JsonArray carvers = new JsonArray();
        biome.getGenerationSettings().getCarvers().forEach(carver -> carvers.add(key.apply(carver)));
        return carvers;
    }
}
