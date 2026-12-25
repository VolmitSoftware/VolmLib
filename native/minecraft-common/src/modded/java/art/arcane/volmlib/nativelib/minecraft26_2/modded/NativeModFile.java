package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import java.nio.file.Path;
import java.util.List;

/** A mod that is not inside another one, with its jar or, in a development setup, its folders. */
public record NativeModFile(NativeModMetadata mod, List<Path> roots) {
    public NativeModFile {
        roots = List.copyOf(roots);
    }
}
