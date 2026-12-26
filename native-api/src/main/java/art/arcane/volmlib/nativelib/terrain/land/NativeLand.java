package art.arcane.volmlib.nativelib.terrain.land;

import art.arcane.volmlib.nativelib.NativeBinding;

import java.util.List;
import java.util.Set;

/**
 * What the running game knows about the land of its dimensions, in the JSON of a datapack of its version. Everything but
 * {@link #dimensions()} may be called from any thread; the registries never change while the game runs.
 */
@NativeBinding("terrain.NativeLandImpl")
public interface NativeLand {
    /** The loaded dimensions, then those of the registry, so an id can be there twice. Server thread only. */
    List<NativeLandDimension> dimensions();

    /** One of {@link #dimensions()} from any thread: the loaded one, then that of the registry, empty when there is none. */
    List<NativeLandDimension> dimensions(String id);

    /**
     * What a dimension of the registry would be if something else had not taken its place there, the most likely first and
     * the present one possibly among them.
     */
    default List<NativeLandDimension> originals(String id) {
        return List.of();
    }

    /** An object that the game replaces whenever it loads its datapacks again. */
    Object datapacks();

    /** The data pack format of the game. */
    LandFormat format();

    /** How a dimension makes its land and where its biomes are. */
    LandTerrain terrain(NativeLandDimension dimension);

    /** The keys of a datapack registry such as {@code worldgen/noise_settings}, empty when the game has none of that name. */
    Set<String> keys(String registry);

    /** An entry of a datapack registry, or null when there is none with this key. */
    LandPart element(String registry, String key);

    /** The datapack or mod that the file of an entry comes from, empty when no file has it. */
    String datapack(String registry, String key);

    /** What a tag of any registry such as {@code block} holds, or null when there is no such tag. */
    List<String> tag(String registry, String tag);
}
