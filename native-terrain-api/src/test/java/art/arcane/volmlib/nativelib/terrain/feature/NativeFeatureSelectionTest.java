package art.arcane.volmlib.nativelib.terrain.feature;

import org.junit.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeFeatureSelectionTest {
    private static final List<List<String>> STEPS = List.of(
            List.of(),
            List.of("minecraft:ore_iron", "mod:ore_tin", "unnamed"),
            List.of("minecraft:trees_plains"));

    @Test
    public void keepsThePositionsOfTheOrder() {
        NativeFeatureSelection selection = select((String key, int step) -> key != null && key.startsWith("mod:"));

        assertEquals(1, selection.size());
        assertFalse(selection.places(0));
        assertTrue(selection.places(1));
        assertFalse(selection.places(1, 0));
        assertTrue(selection.places(1, 1));
        assertFalse(selection.places(2));
    }

    @Test
    public void handsOverTheStepAndAMissingKey() {
        NativeFeatureSelection selection = select((String key, int step) -> key == null || step == 2);

        assertEquals(2, selection.size());
        assertTrue(selection.places(1, 2));
        assertTrue(selection.places(2, 0));
    }

    @Test
    public void nothingAllowedIsEmpty() {
        assertEquals(0, select((String key, int step) -> false).size());
    }

    private interface Rule {
        boolean allows(String key, int step);
    }

    private static NativeFeatureSelection select(Rule rule) {
        Function<String, String> key = (String feature) -> feature.equals("unnamed") ? null : feature;
        return NativeFeatureSelection.of(new NativeImportedFeatureControl() {
            @Override
            public boolean shouldGenerateFeatures() {
                return true;
            }

            @Override
            public boolean shouldGenerate(String featureKey, int step) {
                return rule.allows(featureKey, step);
            }
        }, STEPS, key);
    }
}
