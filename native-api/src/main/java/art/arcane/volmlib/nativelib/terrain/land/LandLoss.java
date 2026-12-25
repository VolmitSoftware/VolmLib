package art.arcane.volmlib.nativelib.terrain.land;

import java.util.Objects;

/**
 * Something the game holds in memory that has no JSON form.
 *
 * @param part   the entry it belongs to, such as {@code worldgen/noise_settings/minecraft:overworld}
 * @param type   the class that cannot be written
 * @param owner  the mod or plugin of that class, empty when nobody claims it
 * @param reason what the game or the class answered
 */
public record LandLoss(String part, String type, String owner, String reason) {
    private static final int LONGEST_REASON = 300;

    public LandLoss {
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(type, "type");
        owner = owner == null ? "" : owner;
        reason = reason == null ? "" : reason.length() > LONGEST_REASON ? reason.substring(0, LONGEST_REASON) : reason;
    }
}
