package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandDimension;
import art.arcane.volmlib.nativelib.terrain.land.LandLoss;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The dimensions that need no level: those of the registry, and what they were before a generator replaced them there. */
public final class LandStems {
    private static final String PART = "dimension";

    private LandStems() {
    }

    /** Null when no level of the dimension is loaded. */
    public static ServerLevel level(MinecraftServer server, String id) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(id)));
    }

    /** A dimension that is not in the registry. Mods that prepare the registry's dimensions at the start never saw it. */
    record Original(LevelStem stem, List<LandLoss> losses) {
    }

    /** The generator and dimension type behind a dimension without a level. */
    public static LevelStem of(NativeLandDimension dimension) {
        return dimension.world() instanceof Original original ? original.stem() : (LevelStem) dimension.world();
    }

    @SuppressWarnings("unchecked")
    static List<NativeLandDimension> registered(LandEncoder encoder) {
        Registry<LevelStem> registry = (Registry<LevelStem>) encoder.registry(Registries.elementsDirPath(Registries.LEVEL_STEM));
        List<NativeLandDimension> dimensions = new ArrayList<>();
        for (LevelStem stem : registry) {
            dimensions.add(new NativeLandDimension(registry.getKey(stem).toString(), stem));
        }
        return dimensions;
    }

    /**
     * The files of all datapacks and mods, then the world's own memory, then the default world type, which is the order in
     * which the game looks for a dimension.
     */
    static List<NativeLandDimension> originals(LandEncoder encoder, ResourceManager datapacks,
                                               Map<ResourceKey<LevelStem>, LevelStem> saved, String id) {
        Identifier key = Identifier.parse(id);
        ResourceKey<LevelStem> dimension = ResourceKey.create(Registries.LEVEL_STEM, key);
        List<NativeLandDimension> originals = new ArrayList<>();
        List<LandLoss> losses = new ArrayList<>();
        for (Resource file : datapacks.getResourceStack(key.withPath(path -> PART + '/' + path + ".json")).reversed()) {
            DataResult<LevelStem> stem = read(encoder, file);
            stem.result().ifPresent(read -> originals.add(new NativeLandDimension(id, new Original(read, List.copyOf(losses)), datapacks)));
            stem.error().ifPresent(error -> losses.add(new LandLoss(PART, "", "",
                    "The dimension file of " + file.sourcePackId() + " cannot be read: " + error.message())));
        }
        LevelStem known = saved.get(dimension);
        if (known != null) {
            originals.add(new NativeLandDimension(id, new Original(known, List.copyOf(losses)), known));
        }
        LevelStem usual = usual(encoder, dimension);
        if (usual != null) {
            losses.add(new LandLoss(PART, "", "",
                    "The world does not say what this dimension was before. This is the one of the game's default world type."));
            originals.add(new NativeLandDimension(id, new Original(usual, List.copyOf(losses)), usual));
        }
        return originals;
    }

    private static DataResult<LevelStem> read(LandEncoder encoder, Resource file) {
        try (Reader reader = file.openAsReader()) {
            return LevelStem.CODEC.parse(encoder.ops(), JsonParser.parseReader(reader));
        } catch (IOException | RuntimeException | LinkageError broken) {
            return DataResult.error(broken::toString);
        }
    }

    private static LevelStem usual(LandEncoder encoder, ResourceKey<LevelStem> dimension) {
        Registry<?> presets = encoder.registry(Registries.elementsDirPath(Registries.WORLD_PRESET));
        return presets.getOptional(WorldPresets.NORMAL.identifier()).orElse(null) instanceof WorldPreset normal
                ? normal.createWorldDimensions().dimensions().get(dimension) : null;
    }
}
