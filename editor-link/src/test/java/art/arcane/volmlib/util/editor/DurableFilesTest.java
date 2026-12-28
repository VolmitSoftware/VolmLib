package art.arcane.volmlib.util.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DurableFilesTest {
    @TempDir Path directory;

    @Test
    void aFileIsReplacedWholeAndNothingIsLeftBeside() throws IOException {
        Path file = directory.resolve("editor/tokens.json");
        DurableFiles.replace(file, "one".getBytes(StandardCharsets.UTF_8));
        DurableFiles.replace(file, "two".getBytes(StandardCharsets.UTF_8));
        assertEquals("two", Files.readString(file));
        try (Stream<Path> beside = Files.list(file.getParent())) { assertEquals(List.of(file), beside.toList()); }
    }

    @Test
    void aFailedReplaceLeavesNoTemporaryFile() throws IOException {
        Path file = directory.resolve("tokens.json");
        Files.createDirectories(file.resolve("inside"));
        assertThrows(IOException.class, () -> DurableFiles.replace(file, new byte[1]));
        try (Stream<Path> beside = Files.list(directory)) { assertEquals(List.of(file), beside.toList()); }
    }
}
