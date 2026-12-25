package terrablender.util;

import terrablender.api.Region;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public final class LevelUtils {
    private LevelUtils() {
    }

    public static Region.Type getRegionTypeForDimension(Object dimensionType) {
        return switch (dimensionType.toString()) {
            case "overworld" -> Region.Type.OVERWORLD;
            case "nether" -> Region.Type.NETHER;
            default -> null;
        };
    }
}
