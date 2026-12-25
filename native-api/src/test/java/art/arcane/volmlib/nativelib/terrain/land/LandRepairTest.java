package art.arcane.volmlib.nativelib.terrain.land;

import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class LandRepairTest {
    private interface Rule {
    }

    private interface Condition {
    }

    private record Block(String id) implements Rule {
    }

    private record Sequence(List<Rule> sequence) implements Rule {
    }

    private record Guarded(Condition condition, Rule then) implements Rule {
    }

    private record Not(Condition target) implements Condition {
    }

    private record Always() implements Condition {
    }

    private record Merged(Rule base, Map<String, Rule> sources) implements Rule {
    }

    private record Direct(Object value) {
    }

    private record Settings(int sea, Rule rule, Optional<Condition> extra) {
    }

    private static final class PlainRule implements Rule {
    }

    private static final class PlainCondition implements Condition {
    }

    private static final Rule NOTHING = new Sequence(List.of());

    private static final LandRepair.Parts PARTS = new LandRepair.Parts() {
        @Override
        public boolean part(Object node) {
            return node instanceof Rule || node instanceof Condition;
        }

        @Override
        public String problem(Object node) {
            return node.toString().contains("Plain") ? "no codec" : null;
        }

        @Override
        public Object substitute(Object node) {
            return node instanceof Rule ? NOTHING : null;
        }

        @Override
        public Object held(Object holder) {
            return holder instanceof Direct direct ? direct.value() : null;
        }

        @Override
        public Object hold(Object value) {
            return new Direct(value);
        }

        @Override
        public String owner(Class<?> type) {
            return "mod";
        }
    };

    private static final Rule STONE = new Block("stone");
    private static final Rule DIRT = new Block("dirt");

    private static LandLoss loss(Class<?> type) {
        return new LandLoss("file", type.getName(), "mod", "no codec");
    }

    @Test
    public void repair_healthyTree_returnsTheSameObject() {
        LandRepair repair = new LandRepair("file", PARTS);
        Settings settings = new Settings(63, new Sequence(List.of(STONE, DIRT)), Optional.of(new Always()));
        assertSame(settings, repair.repair(settings));
        assertEquals(List.of(), repair.losses());
    }

    @Test
    public void repair_brokenRuleInSequence_keepsItsNeighbours() {
        LandRepair repair = new LandRepair("file", PARTS);
        Object result = repair.repair(new Settings(63, new Sequence(List.of(STONE, new PlainRule(), DIRT)), Optional.empty()));
        assertEquals(new Settings(63, new Sequence(List.of(STONE, NOTHING, DIRT)), Optional.empty()), result);
        assertEquals(List.of(loss(PlainRule.class)), repair.losses());
    }

    @Test
    public void repair_brokenCondition_takesItsRuleOut() {
        LandRepair repair = new LandRepair("file", PARTS);
        Rule guarded = new Guarded(new Not(new PlainCondition()), STONE);
        assertEquals(new Sequence(List.of(NOTHING, DIRT)), repair.repair(new Sequence(List.of(guarded, DIRT))));
        assertEquals(List.of(loss(PlainCondition.class)), repair.losses());
    }

    @Test
    public void repair_ruleInsideHolderMapAndOptional_isFound() {
        LandRepair repair = new LandRepair("file", PARTS);
        Direct held = new Direct(new Merged(STONE, Map.of("a", DIRT, "b", new Sequence(List.of(new PlainRule())))));
        assertEquals(new Direct(new Merged(STONE, Map.of("a", DIRT, "b", new Sequence(List.of(NOTHING))))), repair.repair(held));
        assertEquals(new Settings(1, STONE, Optional.empty()),
                repair.repair(new Settings(1, STONE, Optional.of(new PlainCondition()))));
    }

    @Test
    public void repair_sameBrokenObjectTwice_isListedOnce() {
        LandRepair repair = new LandRepair("file", PARTS);
        PlainRule shared = new PlainRule();
        repair.repair(new Sequence(List.of(shared, new Sequence(List.of(shared, new PlainRule())))));
        assertEquals(1, repair.losses().size());
    }

    @Test
    public void repair_nothingLeft_returnsNull() {
        LandRepair repair = new LandRepair("file", PARTS);
        assertNull(repair.repair(new Not(new PlainCondition())));
        assertEquals(1, repair.losses().size());
    }
}
