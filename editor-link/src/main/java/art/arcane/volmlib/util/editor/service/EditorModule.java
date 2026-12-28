package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Optional;

/** What one product adds to the editor: its routes, its events and what it keeps for a token. */
public interface EditorModule<S extends EditorScope> extends AutoCloseable {
    /** Makes the module when the editor opens, before any request can arrive. */
    @FunctionalInterface
    interface Factory<S extends EditorScope> {
        EditorModule<S> open(EditorContext<S> context) throws IOException;
    }

    /** The endpoint for the path after {@code /v1/}, split at each slash and still percent-encoded; empty for none. */
    Optional<EditorRoute<S>> route(String method, String[] segments);

    /** Adds the product's fields to a new stream's {@code open} frame and says what the stream gets. */
    EditorStreams.Feed stream(EditorRequest request, EditorTokens.Token<S> token, JsonObject open) throws EditorError;

    /** Who hears what becomes of links and tokens; empty for {@link EditorNotices}. Asked once, when the editor opens. */
    default Optional<EditorReports<S>> reports() { return Optional.empty(); }

    /** The settings changed; {@link EditorContext#settings} already answers the new ones. */
    default void settings(EditorServiceSettings next) {}

    /** Runs once a second while the editor is reachable. */
    default void tick() {}

    /** A token expired or was revoked; its streams are closed. */
    default void ended(String tokenId) {}

    /** The editor closed both ways in because nobody is paired. */
    default void idle() {}

    @Override
    void close();
}
