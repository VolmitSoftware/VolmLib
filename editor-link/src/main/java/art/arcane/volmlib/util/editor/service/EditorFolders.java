package art.arcane.volmlib.util.editor.service;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * What a pairing may be limited to. {@code option} is the word of the command, such as {@code folders} or {@code packs};
 * {@code kind} and {@code examples} finish the refusal {@code folders take folder names such as shop or shop/sub}.
 */
public record EditorFolders(String option, String kind, String examples, Pattern name) {
    public EditorFolders {
        Objects.requireNonNull(option);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(examples);
        Objects.requireNonNull(name);
    }

    public boolean valid(String folder) { return folder != null && name.matcher(folder).matches(); }
}
