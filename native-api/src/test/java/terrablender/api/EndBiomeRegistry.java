package terrablender.api;

import java.util.List;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public final class EndBiomeRegistry {
    public record Weight(int asInt) {
    }

    public record Wrapper(String data, Weight getWeight) {
    }

    private EndBiomeRegistry() {
    }

    public static List<Wrapper> getHighlandsBiomes() {
        return List.of(new Wrapper("end_highlands", new Weight(10)), new Wrapper("mod:crags", new Weight(4)));
    }

    public static List<Wrapper> getMidlandsBiomes() {
        return List.of();
    }

    public static List<Wrapper> getEdgeBiomes() {
        return List.of();
    }

    public static List<Wrapper> getIslandBiomes() {
        return List.of();
    }
}
