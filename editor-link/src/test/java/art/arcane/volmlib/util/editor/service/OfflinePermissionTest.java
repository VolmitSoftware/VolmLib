package art.arcane.volmlib.util.editor.service;

import static art.arcane.volmlib.util.editor.service.EditorHost.Admin.ADMIN;
import static art.arcane.volmlib.util.editor.service.EditorHost.Admin.NOT_ADMIN;
import static art.arcane.volmlib.util.editor.service.EditorHost.Admin.UNKNOWN;
import static art.arcane.volmlib.util.editor.service.OfflinePermission.Answer.DENIED;
import static art.arcane.volmlib.util.editor.service.OfflinePermission.Answer.GRANTED;
import static art.arcane.volmlib.util.editor.service.OfflinePermission.Answer.UNSET;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OfflinePermissionTest {
    private static final String NODE = "atlas.editor.pair";

    private static EditorHost.Admin held(Set<String> byDefault, Map<String, OfflinePermission.Answer> plugin) {
        return OfflinePermission.held(NODE, List.of("atlas.editor", "atlas.all"), byDefault::contains, (String node) -> Optional.of(plugin.getOrDefault(node, UNSET)), true);
    }

    @Test
    void aNoStaysUnknownWhileAnotherPluginMayKnowMore() {
        assertEquals(UNKNOWN, OfflinePermission.held(NODE, List.of(), (String node) -> false, (String node) -> Optional.empty(), true));
        assertEquals(NOT_ADMIN, OfflinePermission.held(NODE, List.of(), (String node) -> false, (String node) -> Optional.empty(), false));
        assertEquals(ADMIN, OfflinePermission.held(NODE, List.of(), (String node) -> true, (String node) -> Optional.empty(), true));
        assertEquals(NOT_ADMIN, held(Set.of(), Map.of()));
    }

    @Test
    void aParentCountsForWhoeverIsOffline() {
        assertEquals(ADMIN, held(Set.of(), Map.of(NODE, GRANTED)));
        assertEquals(ADMIN, held(Set.of(), Map.of("atlas.all", GRANTED)));
        assertEquals(ADMIN, held(Set.of("atlas.editor"), Map.of()));
        assertEquals(NOT_ADMIN, held(Set.of(), Map.of("atlas.all", DENIED)));
        assertEquals(ADMIN, OfflinePermission.held(NODE, List.of("atlas.all"), "atlas.all"::equals, (String node) -> Optional.empty(), true));
    }

    @Test
    void aNoOfThePermissionPluginWinsOverTheOperatorListAndTheParents() {
        assertEquals(NOT_ADMIN, held(Set.of(NODE), Map.of(NODE, DENIED)));
        assertEquals(NOT_ADMIN, held(Set.of("atlas.all"), Map.of(NODE, DENIED, "atlas.editor", GRANTED)));
        assertEquals(NOT_ADMIN, held(Set.of("atlas.all"), Map.of("atlas.all", DENIED)), "a denied parent brings nothing");
        assertEquals(ADMIN, held(Set.of(NODE), Map.of(NODE, UNSET)), "nothing set leaves the operator list");
    }
}
