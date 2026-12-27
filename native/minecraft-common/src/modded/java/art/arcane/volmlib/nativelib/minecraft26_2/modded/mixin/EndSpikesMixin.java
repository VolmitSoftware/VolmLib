package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonCrystals;
import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** The dragon fight looks for crystals where the pillars of the game would be. */
@Mixin(EndSpikeFeature.class)
public abstract class EndSpikesMixin {
    @Inject(method = "getSpikesForLevel", at = @At("HEAD"), cancellable = true)
    private static void volmlib$ownCrystals(WorldGenLevel level, CallbackInfoReturnable<List<EndSpikeFeature.EndSpike>> callback) {
        if (level instanceof ServerLevel world) {
            List<NativeDragonCrystal> crystals = NativeEndWorlds.dragonCrystals(world);
            if (!crystals.isEmpty()) {
                callback.setReturnValue(NativeDragonCrystals.spikes(crystals));
            }
        }
    }
}
