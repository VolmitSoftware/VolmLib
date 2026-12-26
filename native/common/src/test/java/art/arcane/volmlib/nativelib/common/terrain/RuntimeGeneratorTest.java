package art.arcane.volmlib.nativelib.common.terrain;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeGeneratorTest {
    public record Settings(String generator, String biomeProvider) {}
    private Map<String, Settings> worldGenerators = new HashMap<>();

    @Test void restoresExistingProviderAndGenerator() throws Exception {
        var previous = new Settings("other","climate");
        worldGenerators.put("studio",previous);
        var cleanup = RuntimeOperations.stagePaperGenerator(this,Settings.class,"studio","Iris:runtime");
        assertEquals(new Settings("Iris:runtime","climate"),worldGenerators.get("studio"));
        cleanup.run();
        assertSame(previous,worldGenerators.get("studio"));
    }

    @Test void temporaryEntryDoesNotOutliveCreationOrReplaceLaterChanges() throws Exception {
        var cleanup = RuntimeOperations.stagePaperGenerator(this,Settings.class,"studio","Iris:runtime");
        assertEquals("Iris:runtime",worldGenerators.get("studio").generator());
        cleanup.run();
        assertTrue(worldGenerators.isEmpty());
        cleanup = RuntimeOperations.stagePaperGenerator(this,Settings.class,"studio","Iris:runtime");
        var replacement = new Settings("other",null);
        worldGenerators.put("studio",replacement);
        cleanup.run();
        assertSame(replacement,worldGenerators.get("studio"));
    }

    @Test void stagesWhenTheServerStartsWithAnUnmodifiableMap() throws Exception {
        worldGenerators = Map.of();
        Runnable cleanup = RuntimeOperations.stagePaperGenerator(this, Settings.class, "studio", "Iris:runtime");
        assertEquals("Iris:runtime", worldGenerators.get("studio").generator());
        cleanup.run();
        assertTrue(worldGenerators.isEmpty());
    }

    @Test void keepsOtherWorldsOfAnUnmodifiableMap() throws Exception {
        Settings other = new Settings("other", null);
        worldGenerators = Map.of("lobby", other);
        Runnable cleanup = RuntimeOperations.stagePaperGenerator(this, Settings.class, "studio", "Iris:runtime");
        assertSame(other, worldGenerators.get("lobby"));
        assertEquals("Iris:runtime", worldGenerators.get("studio").generator());
        cleanup.run();
        assertEquals(Map.of("lobby", other), worldGenerators);
    }
}
