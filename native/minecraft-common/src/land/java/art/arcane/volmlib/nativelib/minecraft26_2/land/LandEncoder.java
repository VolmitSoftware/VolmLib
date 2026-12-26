package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandDimension;
import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import art.arcane.volmlib.nativelib.terrain.land.LandLoss;
import art.arcane.volmlib.nativelib.terrain.land.LandPart;
import art.arcane.volmlib.nativelib.terrain.land.LandRepair;
import art.arcane.volmlib.nativelib.terrain.land.LandTerrain;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Writes what the registries of a running game hold in the form of datapack files. It changes nothing in the game. */
public final class LandEncoder {
    private static final String GAME = "net.minecraft.";
    private final LandGame game;
    private final Function<Class<?>, String> owner;
    private final RegistryOps<JsonElement> ops;
    private final Map<String, Registry<?>> registries = new HashMap<>();
    private final Map<String, RegistryDataLoader.RegistryData<?>> files = new HashMap<>();

    /** @param owner the mod or plugin a class belongs to, empty when there is none */
    public LandEncoder(RegistryAccess access, LandGame game, Function<Class<?>, String> owner) {
        this.game = game;
        this.owner = owner;
        this.ops = RegistryOps.create(JsonOps.INSTANCE, access);
        access.registries().forEach(entry -> registries.put(Registries.elementsDirPath(entry.key()), entry.value()));
        for (RegistryDataLoader.RegistryData<?> data : game.registries()) {
            files.put(Registries.elementsDirPath(data.key()), data);
        }
    }

    public LandFormat format() {
        return game.format();
    }

    public Set<String> keys(String registry) {
        Set<String> keys = new TreeSet<>();
        if (files.containsKey(registry) && registries.containsKey(registry)) {
            registries.get(registry).keySet().forEach(key -> keys.add(key.toString()));
        }
        return keys;
    }

    public LandPart element(String registry, String key) {
        RegistryDataLoader.RegistryData<?> data = files.get(registry);
        Identifier id = Identifier.tryParse(key);
        return data == null || id == null || !registries.containsKey(registry) ? null : element(data, registry, id);
    }

    @SuppressWarnings("unchecked")
    private <T> LandPart element(RegistryDataLoader.RegistryData<T> data, String registry, Identifier key) {
        Optional<T> value = ((Registry<T>) registries.get(registry)).getOptional(key);
        if (value.isEmpty()) {
            return null;
        }
        List<LandLoss> losses = new ArrayList<>();
        JsonElement json = writeOrRepair(data.elementCodec(), value.get(), registry + "/" + key, losses);
        if (json instanceof JsonObject object && value.get() instanceof Biome biome) {
            carvers(object, biome, registry + "/" + key, losses);
        }
        return new LandPart(json == null ? null : json.toString(), losses);
    }

    // NeoForge and Forge keep what their biome modifiers did apart from the fields that the codec reads.
    private void carvers(JsonObject json, Biome biome, String part, List<LandLoss> losses) {
        try {
            json.add("carvers", game.carvers(biome, LandEncoder::key));
        } catch (RuntimeException | LinkageError failure) {
            losses.add(loss(part, biome, failure.toString()));
        }
    }

    public List<String> tag(String registry, String tag) {
        Registry<?> values = registries.get(registry);
        return values == null ? null : members(values, tag);
    }

    private <T> List<String> members(Registry<T> registry, String tag) {
        TagKey<T> key = game.tags(registry).filter(candidate -> candidate.location().toString().equals(tag)).findFirst().orElse(null);
        if (key == null) {
            return null;
        }
        List<String> members = new ArrayList<>();
        for (Holder<T> member : registry.getTagOrEmpty(key)) {
            members.add(key(member));
        }
        return members;
    }

    /** The dimensions as the registry has them, whether or not a level of them is loaded. */
    public List<NativeLandDimension> dimensions() {
        return LandStems.registered(this);
    }

    public List<NativeLandDimension> dimensions(String id) {
        return dimensions().stream().filter(dimension -> dimension.id().equals(id)).toList();
    }

    /** The pack that has the file of an entry, empty when none has. */
    public static String datapack(ResourceManager datapacks, String registry, String key) {
        return datapacks.getResource(Identifier.parse(key).withPath(path -> registry + '/' + path + ".json"))
                .map(Resource::sourcePackId).orElse("");
    }

    /**
     * What a dimension would be if nothing had replaced it in the registry, the most likely first.
     *
     * @param saved the dimensions that the world itself remembers
     */
    public List<NativeLandDimension> originals(ResourceManager datapacks, Map<ResourceKey<LevelStem>, LevelStem> saved, String id) {
        return LandStems.originals(this, datapacks, saved, id);
    }

    /** One of {@link #dimensions()} or {@link #originals}. */
    public LandTerrain terrain(NativeLandDimension dimension) {
        LevelStem stem = LandStems.of(dimension);
        List<LandLoss> losses = dimension.world() instanceof LandStems.Original original ? original.losses() : null;
        return new LandTerrainEncoder(this, UnaryOperator.identity(), losses).encode(stem.type(), stem.generator());
    }

    /** @param author the plugin's object behind a generator or biome source that only wraps it, else the same object */
    public LandTerrain terrain(Holder<DimensionType> type, ChunkGenerator generator, UnaryOperator<Object> author) {
        return new LandTerrainEncoder(this, author, null).encode(type, generator);
    }

    /** Null when nothing could be written; what is missing goes to {@code losses}. */
    <T> JsonElement writeOrRepair(Encoder<T> encoder, T value, String part, List<LandLoss> losses) {
        Written direct = write(encoder, value);
        if (direct.json() != null) {
            return direct.json();
        }
        LandRepair repair = new LandRepair(part, new GameParts());
        @SuppressWarnings("unchecked")
        T repaired = (T) repair.repair(value);
        Written second = repaired == null || repaired == value ? direct : write(encoder, repaired);
        losses.addAll(repair.losses());
        if (second.json() == null) {
            losses.add(loss(part, value, second.problem()));
        }
        return second.json();
    }

    <T> Written write(Encoder<T> encoder, T value) {
        try {
            DataResult<JsonElement> result = encoder.encodeStart(ops, value);
            Optional<JsonElement> json = result.result();
            return json.isPresent() ? new Written(json.get(), null)
                    : new Written(null, result.error().map(error -> error.message()).orElse("No answer from its codec."));
        } catch (StackOverflowError endless) {
            return new Written(null, "It contains itself.");
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return new Written(null, failure.toString());
        }
    }

    record Written(JsonElement json, String problem) {
    }

    LandLoss loss(String part, Object broken, String reason) {
        return new LandLoss(part, broken.getClass().getName(), owner(broken.getClass()), reason);
    }

    private String owner(Class<?> type) {
        if (type.getName().startsWith(GAME)) {
            return "minecraft";
        }
        try {
            return owner.apply(type);
        } catch (RuntimeException | LinkageError unknown) {
            return "";
        }
    }

    Registry<?> registry(String name) {
        return registries.get(name);
    }

    RegistryOps<JsonElement> ops() {
        return ops;
    }

    LandGame game() {
        return game;
    }

    /** The key of a registry entry, empty for one that is in no registry. */
    static String key(Holder<?> holder) {
        return holder.unwrapKey().map(LandEncoder::key).orElse("");
    }

    static String key(ResourceKey<?> key) {
        return key.identifier().toString();
    }

    private final class GameParts implements LandRepair.Parts {
        @Override
        public boolean part(Object node) {
            return game.partEncoder(node) != null;
        }

        @Override
        public String problem(Object node) {
            String problem = write(game.partEncoder(node), node).problem();
            Holder<?> reference = problem == null ? null : reference(node);
            if (reference == null) {
                return problem;
            }
            return reference.unwrapKey().isPresent() ? null : problem(reference.value());
        }

        @Override
        public Object substitute(Object node) {
            return game.substitute(node);
        }

        @Override
        public Object held(Object holder) {
            return holder instanceof Holder<?> candidate && candidate.unwrapKey().isEmpty() ? candidate.value() : null;
        }

        @Override
        public Object hold(Object value) {
            return Holder.direct(value);
        }

        @Override
        public String owner(Class<?> type) {
            return LandEncoder.this.owner(type);
        }

        // The game wraps a named rule or density function in a class of its own, which only the codec around it can write.
        private Holder<?> reference(Object node) {
            if (!node.getClass().getName().startsWith(GAME)) {
                return null;
            }
            Holder<?> reference = null;
            for (Field field : node.getClass().getDeclaredFields()) {
                if (field.getType() == Holder.class && !Modifier.isStatic(field.getModifiers())) {
                    try {
                        field.setAccessible(true);
                        reference = (Holder<?>) field.get(node);
                    } catch (IllegalAccessException | RuntimeException hidden) {
                        return null;
                    }
                }
            }
            return reference != null && reference.isBound() && part(reference.value()) ? reference : null;
        }
    }
}
