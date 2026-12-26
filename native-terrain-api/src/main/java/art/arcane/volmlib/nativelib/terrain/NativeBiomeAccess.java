package art.arcane.volmlib.nativelib.terrain;

import art.arcane.volmlib.nativelib.NativeBinding;
import org.bukkit.Location;
import org.bukkit.block.Biome;

@NativeBinding("terrain.NativeBiomeAccessImpl")
public interface NativeBiomeAccess extends NativeRegistryAccess {
    int getBiomeId(Biome biome);

    int getBiomeId(Location location);

    int getBiomeId(String key);

    boolean hasBiome(String key);

    String getTrueBiomeBaseKey(Location location);

    int countCustomBiomes();
}
