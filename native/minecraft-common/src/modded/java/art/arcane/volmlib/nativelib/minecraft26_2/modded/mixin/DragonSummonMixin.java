package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonCrystals;
import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** SUMMONING_PILLARS, the stage that clears 21 blocks around each pillar and builds it again. */
@Mixin(targets = "net.minecraft.world.level.dimension.end.DragonRespawnStage$3")
public abstract class DragonSummonMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void volmlib$ownCrystals(ServerLevel level, EnderDragonFight fight, List<EndCrystal> summoners, int time, CallbackInfo callback) {
        List<NativeDragonCrystal> crystals = NativeEndWorlds.dragonCrystals(level);
        if (!crystals.isEmpty() && NativeDragonCrystals.summon(level, summoners, time, crystals,
                crystal -> crystal.setPermanentlyInvulnerable(true))) {
            callback.cancel();
        }
    }
}
