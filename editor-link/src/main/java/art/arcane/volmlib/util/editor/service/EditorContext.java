package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.DurableWrite;
import art.arcane.volmlib.util.editor.EditorIdentity;
import art.arcane.volmlib.util.editor.EditorRefusal;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** The open editor as its gate and its product's module see it. */
public final class EditorContext<S extends EditorScope> {
    /** Runs a task once, later. A stopped one drops it. */
    @FunctionalInterface
    public interface Later {
        void after(Duration delay, Runnable task);
    }

    /** Work on the file lane that answers a request. {@code token} is the token as the work starts: its scopes may have changed while it waited. */
    @FunctionalInterface
    public interface Work<S extends EditorScope> {
        EditorResponse run(EditorTokens.Token<S> token) throws EditorError, IOException;
    }

    /** Work on the file lane that nobody waits for. */
    @FunctionalInterface
    public interface Quiet {
        void run() throws IOException;
    }

    private final EditorSpec<S> spec;
    private final EditorHost host;
    private final Path data;
    private final Clock clock;
    private final Executor lane;
    private final Later later;
    private final EditorIdentity identity;
    private final EditorTokens<S> tokens;
    private final EditorStreams streams = new EditorStreams();
    private final EditorNotices<S> notices;
    private final EditorWarnings warnings;
    private volatile EditorServiceSettings settings;

    /**
     * Reads the identity and tokens below {@code data}, making the identity on first use. {@code lane} runs file work one task
     * at a time and rejects it when full.
     */
    public EditorContext(EditorSpec<S> spec, EditorHost host, Path data, EditorServiceSettings settings, DurableWrite durable, Clock clock, Executor lane, Later later) throws IOException {
        this.spec = Objects.requireNonNull(spec);
        this.host = Objects.requireNonNull(host);
        this.data = data.toAbsolutePath().normalize();
        this.settings = Objects.requireNonNull(settings);
        this.clock = Objects.requireNonNull(clock);
        this.lane = Objects.requireNonNull(lane);
        this.later = Objects.requireNonNull(later);
        String identityPath = spec.state() + "/identity.json", tokensPath = spec.state() + "/tokens.json";
        identity = EditorIdentity.loadOrCreate(this.data.resolve(identityPath), identityPath, durable);
        tokens = new EditorTokens<>(spec.product(), this.data.resolve(tokensPath), tokensPath, new EditorTokenFormat<>(spec.scopes()), durable, clock, host::warn);
        notices = new EditorNotices<>(host);
        warnings = new EditorWarnings(host::warn, clock);
    }

    public EditorSpec<S> spec() { return spec; }

    public EditorHost host() { return host; }

    /** The product's data folder. */
    public Path data() { return data; }

    public Clock clock() { return clock; }

    public EditorServiceSettings settings() { return settings; }

    void settings(EditorServiceSettings next) { settings = Objects.requireNonNull(next); }

    public EditorIdentity identity() { return identity; }

    public EditorTokens<S> tokens() { return tokens; }

    public EditorStreams streams() { return streams; }

    public EditorNotices<S> notices() { return notices; }

    public EditorWarnings warnings() { return warnings; }

    /** The {@code serverName} setting, else the server's own name. */
    public String serverName() {
        String configured = settings.serverName();
        return EditorServerName.bounded(configured.isBlank() ? host.serverName() : configured);
    }

    /**
     * Answers from the file lane; a full lane refuses with {@code busy} at once. The token is checked again as the work
     * starts, so one revoked or expired while its request waited neither reads nor writes.
     */
    public CompletionStage<EditorResponse> files(EditorTokens.Token<S> token, Work<S> work) throws EditorError {
        CompletableFuture<EditorResponse> result = new CompletableFuture<>();
        try {
            lane.execute(() -> {
                try {
                    result.complete(work.run(tokens.stillValid(token.id())));
                } catch (EditorRefusal refused) {
                    result.complete(EditorReplies.error(EditorError.of(refused)));
                } catch (EditorError refused) {
                    result.complete(EditorReplies.error(refused));
                } catch (IOException | RuntimeException | Error failure) {
                    result.complete(internal(failure));
                }
            });
        } catch (RejectedExecutionException full) {
            throw new EditorError(EditorError.Code.BUSY, "The file lane is full.", 500, null);
        }
        return result;
    }

    /** Runs work on the file lane; false when the lane is full. A failure is logged with {@code failed} before its reason. */
    public boolean files(String failed, Quiet work) {
        try {
            lane.execute(() -> {
                try { work.run(); }
                catch (IOException | RuntimeException | Error failure) { warnings.failed(failed + ": " + failure.getMessage()); }
            });
            return true;
        } catch (RejectedExecutionException full) {
            return false;
        }
    }

    /** Runs a short task once after the delay, on the timer thread. */
    public void later(Duration delay, Runnable task) { later.after(delay, task); }

    /** Logs a failure and answers {@code internal} without its reason. */
    public EditorResponse internal(Throwable failure) {
        host.warn("Editor request failed: " + failure.getClass().getSimpleName() + ": " + failure.getMessage());
        return EditorReplies.error(new EditorError(EditorError.Code.INTERNAL, "The server could not complete the request; see the server log."));
    }
}
