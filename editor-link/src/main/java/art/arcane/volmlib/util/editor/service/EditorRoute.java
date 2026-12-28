package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * One endpoint of a product. {@code scope} is what the token needs, empty for any token. {@code counted}: the request changes
 * something, so it carries the counter header and is never run twice.
 */
public record EditorRoute<S extends EditorScope>(Optional<S> scope, boolean counted, Handler<S> handler) {
    public EditorRoute {
        Objects.requireNonNull(scope);
        Objects.requireNonNull(handler);
    }

    public static <S extends EditorScope> EditorRoute<S> of(S scope, Handler<S> handler) { return new EditorRoute<>(Optional.of(scope), false, handler); }

    public static <S extends EditorScope> EditorRoute<S> counted(S scope, Handler<S> handler) { return new EditorRoute<>(Optional.of(scope), true, handler); }

    /** Answers an admitted request. Runs on the transport's thread, so file work goes to {@link EditorContext#files}. */
    @FunctionalInterface
    public interface Handler<S extends EditorScope> {
        CompletionStage<EditorResponse> handle(EditorRequest request, EditorTokens.Token<S> token) throws EditorError;
    }
}
