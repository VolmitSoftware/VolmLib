package art.arcane.volmlib.nativelib.common.entity;

import art.arcane.volmlib.nativelib.entity.BoatAccess;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public class NativeBoatControl implements BoatAccess {
    private static final VarHandle OUT_OF_CONTROL_TICKS = outOfControlTicks();

    @Override
    public boolean push(Boat boat, Player driver, double x, double y, double z) {
        AbstractBoat vehicle = handle(boat);
        ServerPlayer player = ((CraftPlayer) driver).getHandle();
        if (vehicle.getControllingPassenger() != player) {
            return false;
        }
        player.connection.send(new ClientboundSetEntityMotionPacket(vehicle.getId(), new Vec3(x, y, z)));
        return true;
    }

    @Override
    public void keepRiders(Boat boat) {
        OUT_OF_CONTROL_TICKS.set(handle(boat), 0F);
    }

    private static AbstractBoat handle(Boat boat) {
        return (AbstractBoat) ((CraftEntity) boat).getHandle();
    }

    private static VarHandle outOfControlTicks() {
        try {
            return MethodHandles.privateLookupIn(AbstractBoat.class, MethodHandles.lookup())
                    .findVarHandle(AbstractBoat.class, "outOfControlTicks", float.class);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
