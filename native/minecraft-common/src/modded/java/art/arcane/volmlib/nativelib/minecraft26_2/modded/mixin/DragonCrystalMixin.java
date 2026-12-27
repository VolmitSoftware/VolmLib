package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonCrystals;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ExplosionDamageCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A crystal of the generator hurts whoever is near when it explodes, and leaves its tower standing. */
@Mixin(EndCrystal.class)
public abstract class DragonCrystalMixin {
    // Another mod may change the same call; that is no reason to stop the game.
    @ModifyArg(method = "hurtServer", require = 0, index = 2, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;)V"))
    private ExplosionDamageCalculator volmlib$keepBlocks(ExplosionDamageCalculator usual) {
        return NativeEndWorlds.isOwnCrystal((EndCrystal) (Object) this) ? NativeDragonCrystals.KEEP_BLOCKS : usual;
    }
}
