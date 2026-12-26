package art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureVerticalPlacer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.OceanMonumentStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game makes a saved ocean monument anew at the height of a normal world, wherever it was. */
@Mixin(OceanMonumentStructure.class)
public abstract class OceanMonumentHeightMixin {
    @Inject(method = "regeneratePiecesAfterLoad", at = @At("RETURN"))
    private static void volmlib$keepHeight(ChunkPos chunk, long seed, PiecesContainer saved, CallbackInfoReturnable<PiecesContainer> callback) {
        PiecesContainer made = callback.getReturnValue();
        if (made.pieces().isEmpty()) {
            return;
        }
        StructurePiece building = made.pieces().getFirst();
        int blocks = saved.pieces().getFirst().getBoundingBox().minY() - building.getBoundingBox().minY();
        if (blocks != 0) {
            NativeStructureVerticalPlacer.moveStructurePiece(building, blocks);
        }
    }
}
