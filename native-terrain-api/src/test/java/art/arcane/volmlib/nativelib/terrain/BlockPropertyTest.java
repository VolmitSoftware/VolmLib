package art.arcane.volmlib.nativelib.terrain;

import org.junit.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;

public class BlockPropertyTest {
    private static BlockProperty facing(List<String> values) {
        return new BlockProperty("facing", String.class, "north", values, Function.identity());
    }

    @Test
    public void valuesKeepTheOrderOfTheBlock() {
        assertEquals(List.of("north", "east", "down"), facing(List.of("north", "east", "down")).names());
        assertEquals("[true,false]", BlockProperty.ofBoolean("lit", false).valuesAsJson().toString());
    }

    @Test
    public void orderDoesNotSeparateEqualProperties() {
        BlockProperty first = facing(List.of("north", "east"));
        BlockProperty second = facing(List.of("east", "north"));

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }
}
