package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonGateways;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The first dragon opens the gateways of the generator, and none on the ring of the game. */
@Mixin(EnderDragonFight.class)
public abstract class DragonGatewayMixin {
    @Shadow
    private ServerLevel level;
    @Unique
    private final NativeDragonGateways volmlib$gateways = new NativeDragonGateways();

    @Shadow
    public abstract boolean hasPreviouslyKilledDragon();

    @Shadow
    private void spawnNewGateway(BlockPos place) {
        throw new AssertionError();
    }

    @Inject(method = "spawnNewGateway()V", at = @At("HEAD"), cancellable = true)
    private void volmlib$ownGateways(CallbackInfo callback) {
        if (!NativeEndWorlds.dragonGateways(level).isEmpty()) {
            callback.cancel();
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void volmlib$openGateways(CallbackInfo callback) {
        if (hasPreviouslyKilledDragon()) {
            for (BlockPos place : volmlib$gateways.missing(level, () -> NativeEndWorlds.dragonGateways(level))) {
                spawnNewGateway(place);
            }
        }
    }
}
