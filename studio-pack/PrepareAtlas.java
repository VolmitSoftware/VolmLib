import art.arcane.volmlib.util.studio.VolmitAtlasSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Build-only check. The catalog includes the seven states that intentionally have no geometry. */
public final class PrepareAtlas {
    public static void main(String[] args) throws IOException {
        byte[] archive = VolmitAtlasSource.load(Boolean.parseBoolean(args[0]));
        Set<String> paths = new HashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (!paths.add(entry.getName())) {
                    throw new IOException("Duplicate atlas entry " + entry.getName());
                }
            }
        }
        Set<String> invisible = Set.of("air", "cave_air", "void_air", "barrier", "light", "structure_void", "moving_piston");
        for (String id : Files.readAllLines(Path.of("blocks.txt"))) {
            if (!invisible.contains(id)) {
                require(paths, "studio/blockstates/" + id + ".json");
            }
        }
        for (String id : Files.readAllLines(Path.of("textures.txt"))) {
            require(paths, "assets/minecraft/textures/block/" + id + ".png");
        }
        Path output = Path.of(args[1]);
        Files.createDirectories(output.getParent());
        Files.write(output, archive);
    }

    private static void require(Set<String> paths, String name) throws IOException {
        if (!paths.contains(name)) {
            throw new IOException("VolmitAtlas is missing " + name);
        }
    }
}
