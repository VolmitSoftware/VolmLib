package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** An end portal leads home only from the End, and into the End from every other world. */
@Mixin(EndPortalBlock.class)
public abstract class EndPortalExitMixin {
    // Another mod may redirect the same call; that is no reason to stop the game.
    @Redirect(method = "getPortalDestination", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> volmlib$portalDimension(ServerLevel level) {
        return NativeEndWorlds.dimension(level);
    }
}
