package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import org.junit.Test;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SpigotCallsTest {
    /** Paper adds this method to the block state, so a call to it compiles and then stops a Spigot server. */
    private static final String PAPER_ONLY = "is(Lnet/minecraft/world/level/block/Block;)Z";

    @Test
    public void shouldNotAskBlockStatesTheWayOnlyPaperKnows() throws IOException, URISyntaxException {
        Path classes = Path.of(NativeDragonGateways.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<Path> files;
        try (Stream<Path> tree = Files.walk(classes)) {
            files = tree.filter(path -> path.toString().endsWith(".class")).toList();
        }
        assertFalse(files.isEmpty());

        List<String> callers = new ArrayList<>();
        for (Path file : files) {
            ClassModel type = ClassFile.of().parse(file);
            for (PoolEntry entry : type.constantPool()) {
                if (entry instanceof MemberRefEntry call && (call.name().stringValue() + call.type().stringValue()).equals(PAPER_ONLY)) {
                    callers.add(type.thisClass().asInternalName());
                }
            }
        }

        assertEquals(List.of(), callers);
    }
}
