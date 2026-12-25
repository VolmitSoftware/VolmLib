package art.arcane.volmlib.nativelib.terrain.land;

import java.util.Objects;

/**
 * A dimension of the game, loaded or not.
 *
 * @param world  the platform's own object for it: a Bukkit world, a server level or an entry of the dimension registry
 * @param source the object of the game it comes from. As long as it is the same one, so is the land. It may be a whole
 *               level, so nobody may hold it longer than a request takes.
 */
public record NativeLandDimension(String id, Object world, Object source) {
    public NativeLandDimension {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(source, "source");
    }

    public NativeLandDimension(String id, Object world) {
        this(id, world, world);
    }
}
