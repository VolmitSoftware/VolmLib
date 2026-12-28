package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Scope;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EditorGrantsTest {
    private final EditorGrants<Scope> grants = new EditorGrants<>(ServiceFixtures.TOML);

    private EditorTokens.Grant<Scope> grant(boolean commands, String label, String scopes, String folders, String expires) {
        return grants.grant(Optional.empty(), commands, "atlas.editor.commands", new EditorGrants.Options(label, scopes, folders, expires), 7);
    }

    private String refused(boolean commands, String label, String scopes, String folders, String expires) {
        return assertThrows(IllegalArgumentException.class, () -> grant(commands, label, scopes, folders, expires)).getMessage();
    }

    @Test
    void blankOptionsKeepTheirDefaults() {
        assertEquals(new EditorTokens.Grant<>("", Optional.empty(), List.of(Scope.READ, Scope.DRAW), List.of(), Duration.ofDays(7)), grant(false, " ", "", "", " "));
        assertEquals(new EditorTokens.Grant<>("laptop", Optional.empty(), List.of(Scope.READ), List.of("shop", "shop/sub"), Duration.ofHours(12)), grant(false, "laptop ", "read, read,", " shop,shop/sub,shop", "12h"));
    }

    @Test
    void refusalsSayWhatIsTaken() {
        assertEquals("Unknown scope write; scopes are read, draw, draw:commands", refused(true, "", "read,write", "", ""));
        assertEquals("draw:commands lets the editor draw maps that run console commands; it needs atlas.editor.commands or the console", refused(false, "", "read,draw:commands", "", ""));
        assertEquals("folders take folder names such as shop or shop/sub; ../shop is not one", refused(true, "", "", "../shop", ""));
        assertEquals("expires takes a number with d, h or m, such as 7d", refused(true, "", "", "", "week"));
        assertEquals("expires is at most 365 days", refused(true, "", "", "", "366d"));
        assertEquals("scopes: at least one scope", refused(true, "", ",", "", ""));
        assertEquals("label: at most 64 characters", refused(true, "x".repeat(65), "", "", ""));
        assertEquals(List.of(Scope.DRAW_COMMANDS), grant(true, "", "draw:commands", "", "").scopes());
    }

    @Test
    void lifetimesReadBackAsTheyAreTyped() {
        for (String text : List.of("7d", "12h", "30m", "90m", "365d")) assertEquals(text, EditorGrants.describe(EditorGrants.duration(text)));
        assertEquals("1d", EditorGrants.describe(Duration.ofHours(24)));
    }

    @Test
    void aTokenIsOneLine() {
        Instant now = Instant.parse("2026-12-27T10:00:00Z");
        EditorTokens.Token<Scope> bare = new EditorTokens.Token<>("tok_a", "", "", Optional.empty(), List.of(Scope.READ), List.of(), now, now, Duration.ofDays(7), Optional.empty(), 0, Optional.empty(), now);
        assertEquals("read | expires 2026-12-27T10:00:00Z | last used never | streams 0", grants.describe(bare, 0));
        EditorTokens.Token<Scope> full = new EditorTokens.Token<>("tok_a", "", "laptop", Optional.empty(), List.of(Scope.READ, Scope.DRAW), List.of("shop", "town"), now, now, Duration.ofDays(7),
                Optional.of(now), 0, Optional.of("Firefox"), now);
        assertEquals("\"laptop\" | read draw | folders shop,town | expires 2026-12-27T10:00:00Z | last used 2026-12-27T10:00:00Z | Firefox | streams 2", grants.describe(full, 2));
    }
}
