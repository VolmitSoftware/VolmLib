package art.arcane.volmlib.util.editor.service;

import java.util.Objects;

/**
 * The permission nodes the editor asks its host about: {@code pair} for the editor commands and for keeping a token,
 * {@code commands} for the scope that runs console commands.
 */
public record EditorPermissions(String pair, String commands) {
    public EditorPermissions {
        Objects.requireNonNull(pair);
        Objects.requireNonNull(commands);
    }
}
