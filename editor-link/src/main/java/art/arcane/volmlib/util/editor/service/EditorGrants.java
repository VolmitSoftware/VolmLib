package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorTokens;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** The options of a pair command read into a grant, and tokens written as lines for {@code tokens}. */
public final class EditorGrants<S extends EditorScope> {
    /** The options as typed; a blank one keeps its default. */
    public record Options(String label, String scopes, String folders, String expires) {
        public Options {
            Objects.requireNonNull(label);
            Objects.requireNonNull(scopes);
            Objects.requireNonNull(folders);
            Objects.requireNonNull(expires);
        }
    }

    private final EditorSpec<S> spec;

    public EditorGrants(EditorSpec<S> spec) { this.spec = Objects.requireNonNull(spec); }

    /**
     * {@code admin} is empty for the console. {@code mayRunCommands}: the sender may pair the scope that runs console
     * commands; {@code commandsNeed} names what grants that, such as {@code gloss.editor.commands}.
     *
     * @throws IllegalArgumentException with the text to show the sender
     */
    public EditorTokens.Grant<S> grant(Optional<UUID> admin, boolean mayRunCommands, String commandsNeed, Options options, int tokenDays) {
        List<S> scopes = scopes(options.scopes());
        S commands = spec.scopes().commands();
        if (scopes.contains(commands) && !mayRunCommands) {
            String words = commands.words();
            throw new IllegalArgumentException(commands.wireName() + " lets the editor " + Character.toLowerCase(words.charAt(0)) + words.substring(1) + "; it needs " + commandsNeed + " or the console");
        }
        List<String> folders = split(options.folders());
        EditorFolders named = spec.folders();
        for (String folder : folders)
            if (!named.valid(folder)) throw new IllegalArgumentException(named.option() + " take " + named.kind() + " such as " + named.examples() + "; " + folder + " is not one");
        Duration lifetime = options.expires().isBlank() ? Duration.ofDays(tokenDays) : duration(options.expires().strip());
        return new EditorTokens.Grant<>(options.label().strip(), admin, scopes, folders, lifetime);
    }

    private List<S> scopes(String text) {
        if (text.isBlank()) return spec.scopes().defaults();
        List<S> scopes = new ArrayList<>();
        for (String name : split(text))
            scopes.add(spec.scopes().parse(name).orElseThrow(() -> new IllegalArgumentException("Unknown scope " + name + "; scopes are " + String.join(", ", spec.scopes().names()))));
        return scopes;
    }

    /** The names of a comma-separated option, each once. */
    public static List<String> split(String text) { return Arrays.stream(text.split(",")).map(String::strip).filter((String name) -> !name.isEmpty()).distinct().toList(); }

    static Duration duration(String text) {
        if (!text.matches("[1-9][0-9]{0,5}[dhm]")) throw new IllegalArgumentException("expires takes a number with d, h or m, such as 7d");
        long amount = Long.parseLong(text.substring(0, text.length() - 1));
        Duration duration = switch (text.charAt(text.length() - 1)) {
            case 'd' -> Duration.ofDays(amount);
            case 'h' -> Duration.ofHours(amount);
            default -> Duration.ofMinutes(amount);
        };
        if (duration.compareTo(Duration.ofDays(365)) > 0) throw new IllegalArgumentException("expires is at most 365 days");
        return duration;
    }

    /** A lifetime as {@code expires} takes it: {@code 7d}, {@code 12h} or {@code 30m}. */
    public static String describe(Duration lifetime) {
        if (lifetime.toDays() > 0 && lifetime.equals(Duration.ofDays(lifetime.toDays()))) return lifetime.toDays() + "d";
        if (lifetime.toHours() > 0 && lifetime.equals(Duration.ofHours(lifetime.toHours()))) return lifetime.toHours() + "h";
        return lifetime.toMinutes() + "m";
    }

    /** What {@code tokens} shows after a token's id. */
    public String describe(EditorTokens.Token<S> token, int streams) {
        return (token.label().isEmpty() ? "" : "\"" + token.label() + "\" | ") + String.join(" ", EditorScopes.wireNames(token.scopes()))
                + (token.folders().isEmpty() ? "" : " | " + spec.folders().option() + " " + String.join(",", token.folders()))
                + " | expires " + token.expires() + " | last used " + token.lastUsed().map(Instant::toString).orElse("never")
                + token.client().map((String client) -> " | " + client).orElse("") + " | streams " + streams;
    }
}
