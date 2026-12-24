package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractBoat.class)
public interface BoatStateAccess {
    @Accessor("status")
    AbstractBoat.Status volmlib$status();

    @Accessor("outOfControlTicks")
    void volmlib$outOfControlTicks(float ticks);
}
