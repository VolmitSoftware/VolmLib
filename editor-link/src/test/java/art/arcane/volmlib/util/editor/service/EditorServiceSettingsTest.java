package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EditorServiceSettingsTest {
    @Test
    void anOriginComparesWithoutCaseAndWithoutItsUsualPort() {
        assertEquals(Optional.of("https://gloss.example"), EditorServiceSettings.origin("HTTPS://Gloss.example:443"));
        assertEquals(Optional.of("http://127.0.0.1:8800"), EditorServiceSettings.origin(" http://127.0.0.1:8800 "));
        for (String other : new String[]{"null", "gloss.example", "https://user@gloss.example", "https://gloss.example/", "https://gloss.example?x", "https://gloss.example#x", "not a url"})
            assertEquals(Optional.empty(), EditorServiceSettings.origin(other), other);
        assertTrue(ServiceFixtures.SETTINGS.allowsOrigin("https://ATLAS.example"));
        assertFalse(ServiceFixtures.SETTINGS.allowsOrigin("http://atlas.example"));
    }

    @Test
    void theHostedEditorBaseIsNormalized() {
        assertEquals("https://gloss.example/", EditorUrl.base("HTTPS://Gloss.example"));
        assertEquals("http://127.0.0.1:8800/preview/", EditorUrl.base("http://127.0.0.1:8800/preview?old#fragment"));
        for (String wrong : new String[]{"ftp://gloss.example", "https://user:secret@gloss.example", "gloss.example", "https://", "https://a b"})
            assertThrows(IllegalArgumentException.class, () -> EditorUrl.base(wrong), wrong);
    }

    @Test
    void aServerIsNamedByItsMotdElseItsFolder() {
        assertEquals("Twin Peaks", EditorServerName.fallback("&6Twin <bold>Peaks</bold>\nWelcome", Path.of("/srv/town")));
        assertEquals("town", EditorServerName.fallback("A Minecraft Server", Path.of("/srv/town")));
        assertEquals("town", EditorServerName.fallback("§a \n", Path.of("/srv/town")));
        assertEquals("Minecraft server", EditorServerName.fallback(null, Path.of("/")));
        assertEquals("Minecraft server", EditorServerName.bounded("&a"));
        assertEquals(64, EditorServerName.bounded("x".repeat(80)).length());
    }
}
