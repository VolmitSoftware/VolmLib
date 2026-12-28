package art.arcane.volmlib.util.editor.service;

import com.google.gson.JsonArray;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A product's scopes in the order they are shown. {@code read} opens the event stream. {@code commands} amounts to console
 * access: it is never a default, takes its own permission, and is dropped from a token whose player loses that permission.
 */
public record EditorScopes<S extends EditorScope>(List<S> all, S read, S commands) {
    public EditorScopes {
        all = List.copyOf(all);
        if (!all.contains(Objects.requireNonNull(read)) || !all.contains(Objects.requireNonNull(commands))) throw new IllegalArgumentException("read and commands must be among the scopes");
    }

    /** What a pair command grants unless {@code scopes=} names others: every scope but {@link #commands}. */
    public List<S> defaults() { return all.stream().filter((S scope) -> !scope.equals(commands)).toList(); }

    public Optional<S> parse(String wireName) { return all.stream().filter((S scope) -> scope.wireName().equals(wireName)).findFirst(); }

    public List<String> names() { return wireNames(all); }

    public static List<String> wireNames(List<? extends EditorScope> scopes) { return scopes.stream().map(EditorScope::wireName).toList(); }

    static JsonArray json(List<? extends EditorScope> scopes) { return EditorReplies.strings(wireNames(scopes)); }
}
