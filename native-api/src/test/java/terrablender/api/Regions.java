package terrablender.api;

import java.util.List;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public final class Regions {
    private Regions() {
    }

    public static List<Region> get(Region.Type type) {
        return type == Region.Type.NETHER ? List.of(new Region("minecraft:nether", type, 1, List.of("wastes")))
                : List.of(new Region("minecraft:overworld", type, 10, List.of("plains")), new Region("mod:land", type, 6, List.of("a", "b")));
    }
}
