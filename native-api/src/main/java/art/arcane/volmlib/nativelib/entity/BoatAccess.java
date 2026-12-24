package art.arcane.volmlib.nativelib.entity;

import art.arcane.volmlib.nativelib.NativeBinding;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;

@NativeBinding("entity.NativeBoatAccess")
public interface BoatAccess {
    /**
     * Sets a boat's velocity on its driver's client, which owns the boat's movement. A velocity set on the server
     * entity instead is cleared by the entity tracker mid-flight. Returns false when the player is not driving it.
     */
    boolean push(Boat boat, Player driver, double x, double y, double z);

    /** Restarts vanilla's count towards throwing the riders out of a sunken boat. */
    void keepRiders(Boat boat);
}
