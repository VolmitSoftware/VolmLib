package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The dragon breaks almost every block that it flies through, but none of a generated End. */
@Mixin(EnderDragon.class)
public abstract class DragonWallsMixin {
    // Another mod may redirect the same call; that is no reason to stop the game.
    @Redirect(method = "checkWalls", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean volmlib$keepBlocks(ServerLevel level, BlockPos place, boolean moved) {
        return !NativeEndWorlds.isGeneratedEnd(level) && level.removeBlock(place, moved);
    }
}
