package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import java.nio.file.Path;
import java.util.Optional;

public final class NativeWorldPaths {
    private NativeWorldPaths() {
    }

    public static Optional<Path> root(NativeModdedServer server) {
        return server == null ? Optional.empty()
                : Optional.of(server.root().toAbsolutePath().normalize());
    }
}
