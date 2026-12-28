package art.arcane.volmlib.util.editor.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** The web editor's address that pairing links open. */
public final class EditorUrl {
    private EditorUrl() {}

    /** {@code editorUrl} with scheme and host in lower case and a trailing slash. */
    public static String base(String editorUrl) {
        try {
            URI parsed = new URI(Objects.requireNonNull(editorUrl, "editorUrl"));
            String scheme = parsed.getScheme() == null ? "" : parsed.getScheme().toLowerCase(Locale.ROOT);
            if (parsed.getHost() == null || parsed.getUserInfo() != null || !Set.of("http", "https").contains(scheme)) throw new IllegalArgumentException("editorUrl must be a valid HTTP(S) URL");
            String path = parsed.getPath() == null || parsed.getPath().isEmpty() ? "/" : parsed.getPath().endsWith("/") ? parsed.getPath() : parsed.getPath() + "/";
            return new URI(scheme, null, parsed.getHost().toLowerCase(Locale.ROOT), parsed.getPort(), path, null, null).toASCIIString();
        } catch (URISyntaxException invalid) {
            throw new IllegalArgumentException("editorUrl must be a valid HTTP(S) URL", invalid);
        }
    }
}
