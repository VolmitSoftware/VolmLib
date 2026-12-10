package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.HashMap;
import java.util.Map;

public final class NativeStructureStarts {
    private NativeStructureStarts() {
    }

    public static void remove(ChunkAccess chunk, Structure structure) {
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (!starts.containsKey(structure)) {
            return;
        }
        Map<Structure, StructureStart> retained = new HashMap<>(starts);
        retained.remove(structure);
        chunk.setAllStarts(retained);
    }
}
