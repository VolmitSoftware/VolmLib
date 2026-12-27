package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.server.level.ThreadedLevelLightEngine;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeChunkLightTest {
    @Test
    public void paperLightsAWholeChunkAgain() {
        assertTrue(NativeChunkAccessImpl.lightsWholeChunks(ThreadedLevelLightEngine.class));
    }

    @Test
    public void aServerWithoutThatMethodChangesBlocksOneByOne() {
        assertFalse(NativeChunkAccessImpl.lightsWholeChunks(PlainLightEngine.class));
    }

    private static final class PlainLightEngine {
    }
}
