package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Scope;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EditorTokenFormatTest {
    private final EditorTokenFormat<Scope> format = new EditorTokenFormat<>(ServiceFixtures.SCOPES);

    @Test
    void everythingATokenHoldsSurvives() throws IOException {
        Instant now = Instant.parse("2026-12-27T10:00:00Z");
        EditorTokens.Token<Scope> full = new EditorTokens.Token<>("tok_a", "ab12", "laptop", Optional.of(ServiceFixtures.COOPER), List.of(Scope.READ, Scope.DRAW_COMMANDS), List.of("shop"), now,
                now.plusSeconds(60), Duration.ofDays(7), Optional.of(now), 12, Optional.of("Firefox <3"), now.plusSeconds(5));
        EditorTokens.Token<Scope> bare = new EditorTokens.Token<>("tok_b", "cd34", "", Optional.empty(), List.of(), List.of(), now, now, Duration.ofHours(1), Optional.empty(), 0, Optional.empty(), now);
        EditorTokens.Stored<Scope> stored = new EditorTokens.Stored<>(List.of(full, bare), List.of(new EditorTokens.Ended("tok_c", now, true)));
        assertEquals(stored, format.decode(format.encode(stored)));
    }

    @Test
    void anUnknownScopeIsDamage() {
        String json = "{\"tokens\":[{\"id\":\"tok_a\",\"scopes\":[\"fly\"]}]}";
        assertEquals("unknown scope \"fly\"", assertThrows(IllegalArgumentException.class, () -> format.decode(json)).getMessage());
    }

    @Test
    void aFieldThatIsNotThereIsNamed() {
        assertEquals("tokens is missing", damage("{}"));
        assertEquals("folders is missing", damage("{\"tokens\":[{\"id\":\"tok_a\",\"scopes\":[\"read\"],\"groups\":[]}]}"));
        assertEquals("hash is missing", damage("{\"tokens\":[{\"id\":\"tok_a\",\"scopes\":[],\"folders\":[],\"created\":\"2026-12-27T10:00:00Z\"}]}"));
        assertEquals("expired is missing", damage("{\"tokens\":[],\"ended\":[{\"id\":\"tok_a\",\"expires\":\"2026-12-27T10:00:00Z\"}]}"));
    }

    private String damage(String json) {
        return assertThrows(RuntimeException.class, () -> format.decode(json)).getMessage();
    }
}
