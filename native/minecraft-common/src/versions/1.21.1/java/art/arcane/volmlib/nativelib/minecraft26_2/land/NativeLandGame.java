package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Encoder;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.VerticalAnchor;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

public final class NativeLandGame implements LandGame {
    @Override
    public LandFormat format() {
        return new LandFormat(SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA), 0);
    }

    @Override
    public List<RegistryDataLoader.RegistryData<?>> registries() {
        return RegistryDataLoader.WORLDGEN_REGISTRIES;
    }

    @Override
    public Encoder<Object> partEncoder(Object node) {
        return switch (node) {
            case SurfaceRules.RuleSource rule -> SurfaceRules.RuleSource.CODEC.comap(SurfaceRules.RuleSource.class::cast);
            case SurfaceRules.ConditionSource condition -> SurfaceRules.ConditionSource.CODEC.comap(SurfaceRules.ConditionSource.class::cast);
            case DensityFunction density -> DensityFunctions.DIRECT_CODEC.comap(DensityFunction.class::cast);
            default -> null;
        };
    }

    @Override
    public Object substitute(Object node) {
        return switch (node) {
            case SurfaceRules.RuleSource rule -> nothing();
            case DensityFunction density -> DensityFunctions.zero();
            default -> null;
        };
    }

    @Override
    public Object rule(NoiseGeneratorSettings settings) {
        return settings.surfaceRule();
    }

    @Override
    public String ruleField() {
        return "surface_rule";
    }

    @Override
    public <T> Stream<TagKey<T>> tags(Registry<T> registry) {
        return registry.getTagNames();
    }

    @Override
    public JsonElement carvers(Biome biome, Function<Holder<?>, String> key) {
        JsonObject carvers = new JsonObject();
        for (GenerationStep.Carving step : GenerationStep.Carving.values()) {
            JsonArray keys = new JsonArray();
            biome.getGenerationSettings().getCarvers(step).forEach(carver -> keys.add(key.apply(carver)));
            if (!keys.isEmpty()) {
                carvers.add(step.getSerializedName(), keys);
            }
        }
        return carvers;
    }

    /** The game refuses an empty sequence, so this rule only holds below the world. */
    private static SurfaceRules.RuleSource nothing() {
        return SurfaceRules.ifTrue(SurfaceRules.not(SurfaceRules.yBlockCheck(VerticalAnchor.BOTTOM, 0)),
                SurfaceRules.state(Blocks.AIR.defaultBlockState()));
    }
}
