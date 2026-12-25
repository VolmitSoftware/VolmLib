package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.LandLoss;
import art.arcane.volmlib.nativelib.terrain.land.LandPart;
import art.arcane.volmlib.nativelib.terrain.land.LandPlacement;
import art.arcane.volmlib.nativelib.terrain.land.LandTerrain;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

/** Writes one dimension file, with the complete biome list in place of a preset's name. */
final class LandTerrainEncoder {
    private static final String BIOMES = "worldgen/biome";
    private static final String SETTINGS = "worldgen/noise_settings";
    private static final int DEEPEST_SOURCE = 4;
    private static final String END_REGIONS = "terrablender:end_regions";
    private static final ClassLoader LOADER = TheEndBiomeSource.class.getClassLoader();

    private final LandEncoder encoder;
    private final UnaryOperator<Object> author;
    private final boolean original;
    private final List<LandLoss> losses = new ArrayList<>();
    private LandPart ownSettings;

    /** @param known what is already lost of a dimension that is not in the registry, null for all others */
    LandTerrainEncoder(LandEncoder encoder, UnaryOperator<Object> author, List<LandLoss> known) {
        this.encoder = encoder;
        this.author = author;
        this.original = known != null;
        if (original) {
            losses.addAll(known);
        }
    }

    LandTerrain encode(Holder<DimensionType> type, ChunkGenerator generator) {
        BiomeSource source = generator.getBiomeSource();
        Set<String> possible = possibleBiomes(source);
        JsonElement biomeSource = biomeSource(source, possible);
        JsonObject placement = placement(type, generator, source);
        JsonElement generatorJson = generator(type, generator, biomeSource);
        reportUnplaced(source, possible, biomeSource, placement);
        JsonElement typeJson = encoder.writeOrRepair(DimensionType.CODEC, type, "dimension_type", losses);
        String json = null;
        if (generatorJson != null && typeJson != null) {
            JsonObject dimension = new JsonObject();
            dimension.add("type", typeJson);
            dimension.add("generator", generatorJson);
            json = dimension.toString();
        }
        return new LandTerrain(json, placement == null ? null : placement.toString(), ownSettings, List.copyOf(possible), losses);
    }

    private JsonElement generator(Holder<DimensionType> type, ChunkGenerator generator, JsonElement biomeSource) {
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            JsonElement settings = settings(type, generator.getBiomeSource(), noise.generatorSettings());
            if (settings == null) {
                return null;
            }
            if (generator.getClass() != NoiseBasedChunkGenerator.class) {
                lose("generator", generator, "Written as minecraft:noise, without what its class changes.");
            }
            JsonObject json = new JsonObject();
            json.addProperty("type", "minecraft:noise");
            json.add("settings", settings);
            json.add("biome_source", biomeSource);
            return json;
        }
        LandEncoder.Written written = encoder.write(ChunkGenerator.CODEC, generator);
        if (!(written.json() instanceof JsonObject json)) {
            lose("generator", generator, written.problem());
            return null;
        }
        if (foreign(json)) {
            lose("generator", generator, "Its terrain is code of its own.");
        }
        if (json.has("biome_source")) {
            json.add("biome_source", biomeSource);
        }
        return json;
    }

    private void lose(String part, Object broken, String reason) {
        losses.add(encoder.loss(part, author.apply(broken), reason));
    }

    private JsonElement settings(Holder<DimensionType> type, BiomeSource source, Holder<NoiseGeneratorSettings> settings) {
        boolean named = settings.unwrapKey().isPresent();
        String part = named ? SETTINGS + '/' + LandEncoder.key(settings) : SETTINGS;
        List<LandLoss> lost = named ? new ArrayList<>() : losses;
        Object rule = original ? ruleOfMods(type, source, settings.value(), part) : null;
        if (named && rule == null) {
            return new JsonPrimitive(LandEncoder.key(settings));
        }
        JsonElement json = encoder.writeOrRepair(NoiseGeneratorSettings.DIRECT_CODEC, settings.value(), part, lost);
        JsonElement ruleJson = rule == null ? null : encoder.writeOrRepair(encoder.game().partEncoder(rule), rule, part, lost);
        if (json instanceof JsonObject object && ruleJson != null) {
            object.add(encoder.game().ruleField(), ruleJson);
        }
        if (!named) {
            return json;
        }
        ownSettings = new LandPart(json == null ? null : json.toString(), lost);
        return new JsonPrimitive(LandEncoder.key(settings));
    }

    // TerraBlender puts them into the settings of the registry's dimensions when the server starts.
    private Object ruleOfMods(Holder<DimensionType> type, BiomeSource source, NoiseGeneratorSettings settings, String part) {
        boolean end = source instanceof TheEndBiomeSource
                || type.tags().anyMatch(tag -> tag.location().toString().equals(END_REGIONS));
        try {
            Object rule = encoder.game().rule(settings);
            Object merged = LandPlacement.rule(type, end, rule, LOADER);
            return merged == rule ? null : merged;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            lose(part, settings, "The material rules that mods add in code could not be read: " + cause(failure));
            return null;
        }
    }

    private static Throwable cause(Throwable failure) {
        return failure instanceof InvocationTargetException && failure.getCause() != null ? failure.getCause() : failure;
    }

    private Set<String> possibleBiomes(BiomeSource source) {
        Set<String> biomes = new TreeSet<>();
        try {
            for (Holder<Biome> biome : source.possibleBiomes()) {
                biomes.add(LandEncoder.key(biome));
            }
            biomes.remove("");
        } catch (RuntimeException | LinkageError failure) {
            lose("biome_source", source, failure.toString());
        }
        return biomes;
    }

    private JsonElement biomeSource(BiomeSource source, Set<String> possible) {
        if (source instanceof MultiNoiseBiomeSource noise) {
            JsonElement list = biomeList(parameters(noise));
            if (list != null) {
                return list;
            }
        }
        LandEncoder.Written written = encoder.write(BiomeSource.CODEC, source);
        boolean readable = written.json() instanceof JsonObject json && !foreign(json);
        if (readable) {
            return written.json();
        }
        JsonElement inner = biomeList(innerParameters(source, DEEPEST_SOURCE, Collections.newSetFromMap(new IdentityHashMap<>())));
        String reason = written.problem() == null ? "It places biomes with code of its own." : written.problem();
        lose("biome_source", source, inner == null ? reason : reason + " Written with the biome list inside it.");
        if (inner != null || written.json() != null) {
            return inner != null ? inner : written.json();
        }
        JsonObject fixed = new JsonObject();
        fixed.addProperty("type", "minecraft:fixed");
        fixed.addProperty("biome", possible.isEmpty() ? "minecraft:plains" : possible.iterator().next());
        return fixed;
    }

    private JsonElement biomeList(Climate.ParameterList<Holder<Biome>> parameters) {
        if (parameters == null || !(encoder.write(MultiNoiseBiomeSource.DIRECT_CODEC.codec(), parameters).json() instanceof JsonObject list)) {
            return null;
        }
        JsonObject json = new JsonObject();
        json.addProperty("type", "minecraft:multi_noise");
        json.add("biomes", list.get("biomes"));
        return json;
    }

    private static boolean foreign(JsonObject json) {
        return json.has("type") && !json.get("type").getAsString().startsWith("minecraft:");
    }

    // The getter is private and its name differs between mappings, the types do not.
    private static Climate.ParameterList<Holder<Biome>> parameters(MultiNoiseBiomeSource source) {
        return parameterList(readField(MultiNoiseBiomeSource.class, Either.class, source));
    }

    @SuppressWarnings("unchecked")
    private static Climate.ParameterList<Holder<Biome>> parameterList(Object value) {
        Object current = value instanceof Either<?, ?> either
                ? either.left().isPresent() ? either.left().get() : either.right().orElse(null) : value;
        if (current instanceof Holder<?> holder) {
            current = holder.value();
        }
        if (current instanceof MultiNoiseBiomeSourceParameterList preset) {
            return preset.parameters();
        }
        return current instanceof Climate.ParameterList<?> list && !list.values().isEmpty()
                && list.values().get(0).getSecond() instanceof Holder<?> ? (Climate.ParameterList<Holder<Biome>>) list : null;
    }

    private static Climate.ParameterList<Holder<Biome>> innerParameters(BiomeSource source, int depth, Set<Object> seen) {
        if (depth == 0 || !seen.add(source)) {
            return null;
        }
        for (Class<?> type = source.getClass(); type != null && type != BiomeSource.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                Object value = Modifier.isStatic(field.getModifiers()) ? null : read(field, source);
                Climate.ParameterList<Holder<Biome>> found = value instanceof MultiNoiseBiomeSource noise ? parameters(noise)
                        : value instanceof BiomeSource nested ? innerParameters(nested, depth - 1, seen) : parameterList(value);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Object readField(Class<?> type, Class<?> wanted, Object target) {
        for (Field field : type.getDeclaredFields()) {
            if (field.getType() == wanted && !Modifier.isStatic(field.getModifiers())) {
                return read(field, target);
            }
        }
        return null;
    }

    private static Object read(Field field, Object target) {
        try {
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException hidden) {
            return null;
        }
    }

    private JsonObject placement(Holder<DimensionType> type, ChunkGenerator generator, BiomeSource source) {
        try {
            if (source instanceof TheEndBiomeSource) {
                List<LandPlacement.Area> areas = LandPlacement.end(LOADER);
                return areas.isEmpty() ? null : end(areas);
            }
            Climate.ParameterList<Holder<Biome>> parameters = source instanceof MultiNoiseBiomeSource noise ? parameters(noise) : null;
            LandPlacement.Regions regions = parameters == null ? null : LandPlacement.regions(parameters, encoder.registry(BIOMES));
            if (regions == null && parameters != null && original && generator instanceof NoiseBasedChunkGenerator) {
                regions = LandPlacement.regionsOf(type, encoder.registry(BIOMES), LOADER);
            }
            return regions == null ? null : regions(regions);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            lose("biome_placement", source, "The biomes that mods place in code could not be read: " + cause(failure));
            return null;
        }
    }

    private JsonObject regions(LandPlacement.Regions regions) {
        Set<String> known = encoder.keys(BIOMES);
        JsonArray list = new JsonArray();
        for (LandPlacement.Region region : regions.regions()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", region.name());
            entry.addProperty("weight", region.weight());
            if (!list.isEmpty()) {
                JsonArray biomes = new JsonArray();
                for (Object pair : region.biomes()) {
                    Pair<?, ?> placed = (Pair<?, ?>) pair;
                    String biome = biome(placed.getSecond());
                    JsonElement parameters = encoder.write(Climate.ParameterPoint.CODEC, (Climate.ParameterPoint) placed.getFirst()).json();
                    if (known.contains(biome) && parameters != null) {
                        JsonObject json = new JsonObject();
                        json.add("parameters", parameters);
                        json.addProperty("biome", biome);
                        biomes.add(json);
                    }
                }
                if (biomes.isEmpty()) {
                    continue;
                }
                entry.add("biomes", biomes);
            }
            list.add(entry);
        }
        JsonObject tiles = new JsonObject();
        tiles.addProperty("size", regions.size());
        tiles.add("list", list);
        JsonObject json = new JsonObject();
        json.add("regions", tiles);
        return json;
    }

    private static JsonObject end(List<LandPlacement.Area> areas) {
        JsonArray list = new JsonArray();
        for (LandPlacement.Area area : areas) {
            JsonObject entry = new JsonObject();
            entry.addProperty("area", area.area());
            if (area.of() != null) {
                entry.addProperty("of", biome(area.of()));
            }
            if (area.size() > 0) {
                entry.addProperty("size", area.size());
            }
            JsonArray biomes = new JsonArray();
            for (LandPlacement.Choice choice : area.biomes()) {
                JsonObject json = new JsonObject();
                json.addProperty("biome", biome(choice.biome()));
                json.addProperty("weight", choice.weight());
                biomes.add(json);
            }
            entry.add("biomes", biomes);
            list.add(entry);
        }
        JsonObject json = new JsonObject();
        json.add("end", list);
        return json;
    }

    private static String biome(Object key) {
        return key instanceof ResourceKey<?> resource ? LandEncoder.key(resource)
                : key instanceof Holder<?> holder ? LandEncoder.key(holder) : key.toString();
    }

    private void reportUnplaced(BiomeSource source, Set<String> possible, JsonElement biomeSource, JsonObject placement) {
        Set<String> placed = new TreeSet<>();
        strings(biomeSource, placed);
        strings(placement, placed);
        boolean end = source instanceof TheEndBiomeSource;
        List<String> unplaced = possible.stream()
                .filter(biome -> !placed.contains(biome) && !(end && biome.startsWith("minecraft:"))).toList();
        if (!unplaced.isEmpty()) {
            lose("biome_source", source, "Biomes placed in code, their place is not known: " + String.join(", ", unplaced));
        }
    }

    private static void strings(JsonElement json, Set<String> found) {
        if (json == null) {
            return;
        }
        if (json.isJsonArray()) {
            json.getAsJsonArray().forEach(element -> strings(element, found));
        } else if (json.isJsonObject()) {
            json.getAsJsonObject().asMap().values().forEach(element -> strings(element, found));
        } else if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            found.add(json.getAsString());
        }
    }
}
