package art.arcane.volmlib.nativelib.terrain;

import org.bukkit.World;

public interface NativeWorldClock {
    boolean hasMutableClock(World world) throws ReflectiveOperationException;
}
