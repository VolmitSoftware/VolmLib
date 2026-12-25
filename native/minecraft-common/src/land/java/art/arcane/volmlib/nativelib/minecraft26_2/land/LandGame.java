package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import com.google.gson.JsonElement;
import com.mojang.serialization.Encoder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

/** What differs between game versions for {@link LandEncoder}. */
public interface LandGame {
    LandFormat format();

    /** The registries that datapacks fill, with the codec of their files. */
    List<RegistryDataLoader.RegistryData<?>> registries();

    /** The codec of a rule, condition or density function, or null for anything else. */
    Encoder<Object> partEncoder(Object node);

    /** What stands in for a part that cannot be written: a rule that places nothing, a density of zero, null for a condition. */
    Object substitute(Object node);

    /** The material rule of noise settings, in the form that {@link #partEncoder} takes. */
    Object rule(NoiseGeneratorSettings settings);

    /** The name of that rule in the file. */
    String ruleField();

    <T> Stream<TagKey<T>> tags(Registry<T> registry);

    /** The carvers a biome has now, in the form of its file. */
    JsonElement carvers(Biome biome, Function<Holder<?>, String> key);
}
