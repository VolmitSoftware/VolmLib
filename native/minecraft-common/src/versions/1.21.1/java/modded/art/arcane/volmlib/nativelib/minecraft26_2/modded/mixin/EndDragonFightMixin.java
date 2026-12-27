package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeDragonFight;
import art.arcane.volmlib.nativelib.minecraft26_2.modded.NativeEndWorlds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** This version fights the dragon only in the world minecraft:the_end, and only with the game's own dimension type. */
@Mixin(ServerLevel.class)
public abstract class EndDragonFightMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void volmlib$startDragonFight(CallbackInfo callback) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (NativeEndWorlds.isGeneratedEnd(level)) {
            level.setDragonFight(new EndDragonFight(level, level.getSeed(), NativeDragonFight.of(level).fight()));
        }
    }

    @Redirect(method = "saveLevelData", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/storage/WorldData;setEndDragonFightData(Lnet/minecraft/world/level/dimension/end/EndDragonFight$Data;)V"))
    private void volmlib$saveDragonFight(WorldData saved, EndDragonFight.Data fight) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (NativeEndWorlds.isGeneratedEnd(level)) {
            NativeDragonFight.of(level).keep(fight);
        } else {
            saved.setEndDragonFightData(fight);
        }
    }
}
