package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import art.arcane.volmlib.util.editor.EditorFixtures.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditorWarningsTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-27T10:00:00Z"));
    private final List<String> lines = new ArrayList<>();
    private final EditorWarnings warnings = new EditorWarnings(lines::add, clock);

    @Test
    void aSteadyFloodIsOneLineAMinute() {
        for (int second = 0; second < 120; second++) {
            warnings.limited("tok_a");
            clock.advance(Duration.ofSeconds(1));
            warnings.tick(" (limits)");
        }
        assertEquals(List.of("Editor tok_a: 60 requests refused by the rate limit in the last 60 s (limits)", "Editor tok_a: 60 requests refused by the rate limit in the last 60 s (limits)"), lines);
    }

    @Test
    void aSharedCapHoldsBackKeysThatAreDueThemselves() {
        assertTrue(warnings.due("a", Duration.ofHours(1), "all", Duration.ofMinutes(1)));
        assertFalse(warnings.due("b", Duration.ofHours(1), "all", Duration.ofMinutes(1)));
        clock.advance(Duration.ofMinutes(1));
        assertTrue(warnings.due("b", Duration.ofHours(1), "all", Duration.ofMinutes(1)));
        clock.advance(Duration.ofMinutes(1));
        assertFalse(warnings.due("a", Duration.ofHours(1), "all", Duration.ofMinutes(1)));
    }

    @Test
    void aClockPutBackSilencesNothing() {
        assertTrue(warnings.due("a", Duration.ofHours(1)));
        clock.advance(Duration.ofDays(-365));
        assertTrue(warnings.due("a", Duration.ofHours(1)));
        assertFalse(warnings.due("a", Duration.ofHours(1)));
    }

    @Test
    void textFromABrowserStaysOnOneLine() { assertEquals("a?b?c?", EditorNotices.printable("a\nb\u202Ec\u2028")); }
}
