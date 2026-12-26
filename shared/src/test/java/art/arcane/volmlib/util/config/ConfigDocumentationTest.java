package art.arcane.volmlib.util.config;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class ConfigDocumentationTest {
    @Test
    public void annotatedImpactEmitsAnEffectLine() throws Exception {
        List<String> lines = comments("annotated", false);

        assertEquals(List.of("Explicit summary.", "Effect: Explicit impact."), lines);
    }

    @Test
    public void annotationWithoutImpactEmitsSummaryOnly() throws Exception {
        List<String> lines = comments("annotatedWithoutImpact", false);

        assertEquals(List.of("Explicit summary."), lines);
    }

    @Test
    public void genericAnnotatedImpactIsSuppressed() throws Exception {
        List<String> lines = comments("annotatedWithGenericImpact", false);

        assertEquals(List.of("Explicit summary."), lines);
    }

    @Test
    public void unannotatedFieldsNeverGainAnEffectLine() throws Exception {
        assertEquals(1, comments("unannotatedFlag", false).size());
        assertEquals(1, comments("unannotatedCooldownMillis", 0L).size());
        assertEquals(1, comments("unannotatedOverrides", new LinkedHashMap<String, String>()).size());
        assertFalse(comments("unannotatedFlag", false).get(0).startsWith("Effect:"));
        assertFalse(comments("unannotatedCooldownMillis", 0L).get(0).startsWith("Effect:"));
        assertFalse(comments("unannotatedOverrides", new LinkedHashMap<String, String>()).get(0).startsWith("Effect:"));
    }

    private static List<String> comments(String fieldName, Object value) throws Exception {
        Field field = Fixture.class.getDeclaredField(fieldName);
        return ConfigDocumentation.buildFieldComments("core-config", "fixture", field, value);
    }

    private static final class Fixture {
        @ConfigDoc(value = "Explicit summary.", impact = "Explicit impact.")
        private boolean annotated = false;
        @ConfigDoc(value = "Explicit summary.")
        private boolean annotatedWithoutImpact = false;
        @ConfigDoc(value = "Explicit summary.", impact = "True enables this behavior and false disables it.")
        private boolean annotatedWithGenericImpact = false;
        private boolean unannotatedFlag = false;
        private long unannotatedCooldownMillis = 0;
        private Map<String, String> unannotatedOverrides = new LinkedHashMap<>();
    }
}
