package terrablender.api;

import java.util.List;
import java.util.function.Consumer;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public class Region {
    public enum Type { OVERWORLD, NETHER }

    private final String name;
    private final Type type;
    private final int weight;
    private final List<String> biomes;

    public Region(String name, Type type, int weight, List<String> biomes) {
        this.name = name;
        this.type = type;
        this.weight = weight;
        this.biomes = biomes;
    }

    public String getName() {
        return name;
    }

    public Type getType() {
        return type;
    }

    public int getWeight() {
        return weight;
    }

    public void addBiomes(Object registry, Consumer<Object> mapper) {
        biomes.forEach(biome -> mapper.accept(registry + "/" + biome));
    }
}
