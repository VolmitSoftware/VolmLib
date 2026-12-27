package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonGateways;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A gateway looks for its far side only in the End, and the way back ends where the generator wants it. */
@Mixin(TheEndGatewayBlockEntity.class)
public abstract class EndGatewayMixin {
    // Another mod may redirect the same call; that is no reason to stop the game.
    @Redirect(method = "getPortalPosition", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> volmlib$gatewayDimension(ServerLevel level) {
        return NativeEndWorlds.dimension(level);
    }

    @Inject(method = "findExitPosition", at = @At("HEAD"), cancellable = true)
    private static void volmlib$ownReturn(Level level, BlockPos gateway, CallbackInfoReturnable<BlockPos> callback) {
        BlockPos own = level instanceof ServerLevel world
                ? NativeDragonGateways.returnPosition(NativeEndWorlds.dragonGateways(world), gateway) : null;
        if (own != null) {
            callback.setReturnValue(own);
        }
    }
}
