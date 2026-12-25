package art.arcane.volmlib.nativelib.terrain.land;

import java.util.List;

/**
 * The land of one dimension.
 *
 * @param json      the dimension file, null when its generator cannot be written
 * @param placement where mods put biomes beside the biome source, null when none does
 * @param settings  the noise settings that the dimension file names, null when they are those of the registry
 * @param biomes    every biome the dimension can have
 */
public record LandTerrain(String json, String placement, LandPart settings, List<String> biomes, List<LandLoss> losses) {
    public LandTerrain {
        biomes = List.copyOf(biomes);
        losses = List.copyOf(losses);
    }
}
