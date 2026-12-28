package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.DurableWrite;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.PairingCode;
import java.io.IOException;
import java.net.BindException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A product's editor on this server: identity, tokens, the listener, the relay client and the product's
 * {@link EditorModule}. Both ways in open with the first pairing link, or at start while a token is left, and close once
 * nobody has been paired for {@link #LINGER}, so a server nobody pairs opens no port and dials nothing.
 *
 * <p>A settings change applies live: {@code enabled} opens or closes the whole editor, a relay key restarts only the relay
 * client, a bind key only the listener, the rest swaps in place. Tokens, links and the identity survive every restart.
 */
public final class EditorService<S extends EditorScope> implements AutoCloseable {
    /** How long both ways stay open after the last token or link ended, so a browser that was closed then still hears why. */
    public static final Duration LINGER = Duration.ofDays(1);
    /** How long the relay may be down before a player with an open link hears it, when no listener runs. */
    static final Duration RELAY_GRACE = Duration.ofSeconds(15);
    /** Seconds until a listener that could not open is tried again. */
    static final int LISTENER_RETRY = 30;

    /** A pairing link as the player opens it. */
    public record Link<S>(String url, EditorTokens.Pairing<S> pairing) {}

    private final EditorSpec<S> spec;
    private final Path data;
    private final EditorHost host;
    private final DurableWrite durable;
    private final EditorModule.Factory<S> modules;
    private final EditorWays ways;
    private final Clock clock;
    private final EditorWarnings warnings;
    private volatile EditorServiceSettings settings;
    private EditorContext<S> context;
    private EditorModule<S> module;
    private EditorGate<S> gate;
    /** Null when the host has a lane of its own. */
    private ThreadPoolExecutor files;
    /** Not guarded, since a module may ask for {@link #later} under its own lock. */
    private volatile ScheduledExecutorService timers;
    private final List<ScheduledFuture<?>> periodic = new ArrayList<>();
    private ScheduledFuture<?> frames;
    private boolean awake;
    private EditorWays.Listener listener;
    private EditorWays.Relay relay;
    private String state = "not started";
    private String listenerProblem = "";
    private int listenerWaited;
    private Instant needed = Instant.MIN;
    private Instant relayDown;
    /** Open links that carry no direct address. */
    private final Set<String> relayOnly = new HashSet<>();

    public EditorService(EditorSpec<S> spec, Path data, EditorHost host, EditorServiceSettings settings, DurableWrite durable, EditorModule.Factory<S> modules, Clock clock) {
        this(spec, data, host, settings, durable, modules, clock, EditorWays.real(spec.product(), data, host));
    }

    public EditorService(EditorSpec<S> spec, Path data, EditorHost host, EditorServiceSettings settings, DurableWrite durable, EditorModule.Factory<S> modules, Clock clock, EditorWays ways) {
        this.spec = Objects.requireNonNull(spec);
        this.data = data.toAbsolutePath().normalize();
        this.host = Objects.requireNonNull(host);
        this.settings = Objects.requireNonNull(settings);
        this.durable = Objects.requireNonNull(durable);
        this.modules = Objects.requireNonNull(modules);
        this.clock = Objects.requireNonNull(clock);
        this.ways = Objects.requireNonNull(ways);
        warnings = new EditorWarnings(host::warn, clock);
    }

    /** Opens the editor's state, and both ways in when a token is left. A listener failure leaves the relay. */
    public synchronized void start() throws IOException {
        if (context != null) throw new IllegalStateException("The editor service is already running");
        open();
    }

    private void open() throws IOException {
        if (!settings.enabled()) {
            state = "disabled; " + spec.names().set("enabled", "true");
            return;
        }
        Optional<Executor> given = host.files();
        if (given.isEmpty()) files = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(256), Thread.ofPlatform().daemon().name(spec.product().thread("files")).factory());
        timers = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name(spec.product().thread("timers")).factory());
        try {
            context = new EditorContext<>(spec, host, data, settings, durable, clock, given.orElse(files), this::later);
            module = modules.open(context);
        } catch (IOException | RuntimeException failure) {
            state = "failed: " + failure.getMessage();
            shut();
            throw failure;
        }
        gate = new EditorGate<>(context, module);
        state = "ready";
        if (paired()) wake();
    }

    private void later(Duration delay, Runnable task) {
        ScheduledExecutorService current = timers;
        if (current == null) return;
        try { current.schedule(guard(task), delay.toMillis(), TimeUnit.MILLISECONDS); }
        catch (RejectedExecutionException stopped) { /* The editor is closing. */ }
    }

    private boolean paired() { return !context.tokens().list().isEmpty() || !context.tokens().openPairings().isEmpty(); }

    private void wake() {
        needed = clock.instant();
        if (awake) return;
        awake = true;
        periodic.add(timers.scheduleAtFixedRate(guard(this::second), 1, 1, TimeUnit.SECONDS));
        periodic.add(timers.scheduleAtFixedRate(guard(gate::recheckAdmins), 60, 60, TimeUnit.SECONDS));
        frames = scheduleFrames();
        openRelay();
        openListener();
    }

    private void sleep() {
        awake = false;
        periodic.forEach((ScheduledFuture<?> task) -> task.cancel(false));
        periodic.clear();
        if (frames != null) frames.cancel(false);
        frames = null;
        relayDown = null;
        closeRelay();
        closeListener();
    }

    private ScheduledFuture<?> scheduleFrames() {
        long millis = Math.max(10, 1000 / settings.eventFramesPerSecond());
        return timers.scheduleAtFixedRate(guard(context.streams()::tick), millis, millis, TimeUnit.MILLISECONDS);
    }

    /** Runs once a second while awake. */
    void second() {
        EditorGate<S> opened;
        EditorModule<S> active;
        synchronized (this) {
            if (!awake) return;
            opened = gate;
            active = module;
        }
        try { opened.housekeeping(); }
        catch (IOException failure) { host.warn("Editor token housekeeping failed: " + failure.getMessage()); }
        boolean idle = false;
        synchronized (this) {
            if (gate != opened || !awake) return;
            relayCheck();
            if (listener == null && ++listenerWaited >= LISTENER_RETRY) openListener();
            if (paired()) needed = clock.instant();
            else if (!clock.instant().isBefore(needed.plus(LINGER))) {
                sleep();
                idle = true;
            }
        }
        if (idle) active.idle();
        else active.tick();
    }

    /** Tells players once whose open link carries only the relay when the relay stayed unreachable. */
    private void relayCheck() {
        List<EditorTokens.Open<S>> links = context.tokens().openPairings();
        relayOnly.retainAll(links.stream().map((EditorTokens.Open<S> open) -> open.tokenId()).toList());
        if (relay == null || relay.isRegistered()) {
            relayDown = null;
            return;
        }
        Instant now = clock.instant();
        if (relayDown == null) relayDown = now;
        if (now.isBefore(relayDown.plus(RELAY_GRACE))) return;
        for (EditorTokens.Open<S> open : links)
            if (relayOnly.contains(open.tokenId()) && context.warnings().due("relay notice " + open.tokenId(), Duration.ofHours(1)))
                gate.reports().refused(open, "the relay " + settings.relayUrl() + " is unreachable");
    }

    private void openRelay() {
        if (!settings.relayEnabled() || relay != null) return;
        relay = ways.dial(settings.relay(), context.identity(), gate);
        host.log("Editor relay connecting to " + settings.relayUrl() + " as " + context.identity().fingerprint());
    }

    private void closeRelay() {
        if (relay != null) relay.close();
        relay = null;
    }

    private void openListener() {
        listenerWaited = 0;
        if (!settings.listenerEnabled()) return;
        try {
            listener = ways.listen(settings.listener(), gate);
            listenerProblem = "";
            host.log("Editor " + listener.describe());
        } catch (IOException | RuntimeException failure) {
            String reason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            String problem = failure instanceof BindException ? "cannot bind " + settings.listenAddress() + ":" + settings.port() + " (" + reason + "); set " + spec.names().key("port")
                    + " to a free port or " + spec.names().orSet("listenerEnabled", "false") + (settings.relayEnabled() ? ". The relay still works" : "") : reason;
            if (!problem.equals(listenerProblem)) host.warn("Editor listener failed: " + problem);
            listenerProblem = problem;
        }
    }

    private void closeListener() {
        if (listener != null) listener.close();
        listener = null;
        listenerProblem = "";
    }

    /** Applies changed settings. */
    public synchronized void settings(EditorServiceSettings next) {
        EditorServiceSettings current = settings;
        if (current.equals(next)) return;
        settings = Objects.requireNonNull(next);
        String file = spec.names().file();
        if (current.enabled() != next.enabled() || context == null) {
            shut();
            host.log(next.enabled() ? "Editor enabled by " + file : "Editor disabled by " + file);
            try { open(); }
            catch (IOException | RuntimeException failure) { host.warn("Editor settings could not be applied: " + failure.getMessage()); }
            return;
        }
        context.settings(next);
        module.settings(next);
        if (!awake) return;
        if (current.eventFramesPerSecond() != next.eventFramesPerSecond()) {
            frames.cancel(false);
            frames = scheduleFrames();
        }
        if (current.relayChanged(next)) {
            boolean connected = relay != null;
            closeRelay();
            openRelay();
            if (!next.relayEnabled() && connected) host.log("Editor relay stopped by " + file);
        }
        if (current.rebind(next) || listener == null && next.listenerEnabled()) {
            closeListener();
            openListener();
            if (!next.listenerEnabled()) host.log("Editor listener stopped by " + file);
        } else if (listener != null) listener.settings(next.listener());
    }

    /** The task with its failures logged. */
    Runnable guard(Runnable task) {
        return () -> {
            try { task.run(); }
            catch (RuntimeException | Error failure) { warnings.failed("Editor task failed: " + failure.getClass().getSimpleName() + ": " + failure.getMessage()); }
        };
    }

    /** The open editor, empty while disabled, failed or stopped. */
    public synchronized Optional<EditorContext<S>> context() { return Optional.ofNullable(context); }

    public EditorSpec<S> spec() { return spec; }

    public EditorServiceSettings settings() { return settings; }

    /**
     * A pairing link for the pair command. {@code nearby}: the sender sits at this computer, so the link may name a listener
     * on loopback; anyone else gets that address only when there is no relay to use instead.
     *
     * @throws IOException with the text to show the sender
     */
    public synchronized Link<S> pair(EditorTokens.Grant<S> grant, boolean nearby) throws IOException {
        if (context == null) throw new IOException("The editor is " + state);
        String unreachable = "Nothing can reach this server: ";
        if (!settings.listenerEnabled() && !settings.relayEnabled())
            throw new IOException(unreachable + "enable " + spec.names().key("listenerEnabled") + " or " + spec.names().also("relayEnabled"));
        wake();
        Optional<String> direct = directUrl(nearby || !settings.relayEnabled());
        Optional<String> relayUrl = settings.relayEnabled() ? Optional.of(settings.relayUrl()) : Optional.empty();
        if (direct.isEmpty() && relayUrl.isEmpty())
            throw new IOException(unreachable + (listener == null ? "the listener failed: " + listenerProblem : spec.names().set("advertisedUrl", "its address")));
        EditorTokens.Pairing<S> pairing;
        try { pairing = context.tokens().pair(grant); }
        catch (IllegalStateException full) { throw new IOException(full.getMessage()); }
        PairingCode code;
        try {
            code = new PairingCode(spec.product(), direct, relayUrl, context.identity().fingerprint(), context.identity().serverKey(), pairing.tokenId(), pairing.secret(),
                    pairing.expires(), Optional.of(grant.label()).filter((String label) -> !label.isEmpty()), Optional.of(context.serverName()),
                    EditorScopes.wireNames(grant.scopes()), grant.folders());
        } catch (IllegalArgumentException refused) {
            context.tokens().revoke(pairing.tokenId());
            throw new IOException("Cannot build a pairing link: " + refused.getMessage());
        }
        if (direct.isEmpty()) relayOnly.add(pairing.tokenId());
        return new Link<>(EditorUrl.base(settings.editorUrl()) + "#/pair/" + code.encode(), pairing);
    }

    /** The address a browser uses on the direct path: advertisedUrl, or the listener when TLS or loopback allow. */
    private Optional<String> directUrl(boolean loopback) {
        if (!settings.advertisedUrl().isEmpty()) return Optional.of(settings.advertisedUrl());
        if (listener == null) return Optional.empty();
        String address = settings.listenAddress();
        if (settings.tls())
            return address.equals("0.0.0.0") || address.equals("::") ? Optional.empty() : Optional.of("https://" + (address.contains(":") ? "[" + address + "]" : address) + ":" + listener.port());
        if (!loopback || !EditorServiceSettings.loopback(address)) return Optional.empty();
        // Browsers allow plain http:// from an https:// page only to 127.0.0.1 and localhost; localhost also reaches ::1.
        return Optional.of((address.equals("127.0.0.1") ? "http://127.0.0.1:" : "http://localhost:") + listener.port());
    }

    /** Revokes one token or link, or {@code all}, and returns the ids. */
    public List<String> revoke(String idOrAll) throws IOException {
        EditorGate<S> active;
        synchronized (this) {
            if (context == null) throw new IOException("The editor is " + state);
            active = gate;
        }
        return active.revoke(idOrAll, "by command");
    }

    /** Two lines: state with listener, relay and counts; then the fingerprint and the first problem. */
    public synchronized List<String> status() {
        if (context == null) return List.of("Editor " + state);
        String problem = problem();
        return List.of("Editor " + state + " | " + (listener == null ? listenerState() : listener.describe()) + " | " + relayState(true) + " | " + counts() + " | " + context.streams().open() + " streams",
                "Fingerprint " + context.identity().fingerprint() + (problem.isEmpty() ? "" : " | " + problem));
    }

    /** The short form of {@link #status} for chat. */
    public synchronized String headline() {
        if (context == null) return "Editor " + state;
        String problem = problem();
        return "Editor " + state + " | " + (listener == null ? listenerState() : "listener :" + listener.port()) + " | " + relayState(false) + " | " + counts() + (problem.isEmpty() ? "" : " | " + problem);
    }

    private String relayState(boolean full) {
        if (relay == null) return settings.relayEnabled() ? "relay waits for the first pairing" : "relay off";
        return "relay " + (full ? settings.relayUrl() + " " : "") + (relay.isRegistered() ? "registered" : relay.unreachableReason().isPresent() ? "unreachable" : "connecting");
    }

    private String listenerState() {
        if (!settings.listenerEnabled()) return "listener off";
        return listenerFailed() ? "listener failed" : "listener waits for the first pairing";
    }

    private String counts() {
        int waiting = context.tokens().openPairings().size(), tokens = context.tokens().list().size();
        return tokens + (tokens == 1 ? " token" : " tokens") + (waiting == 0 ? "" : ", " + waiting + (waiting == 1 ? " pairing" : " pairings"));
    }

    /** What keeps the editor from working fully, or empty. */
    public synchronized String problem() {
        if (context == null) return "";
        if (listenerFailed()) return "listener failed" + (listenerProblem.isEmpty() ? "" : ": " + listenerProblem);
        if (!settings.listenerEnabled() && !settings.relayEnabled()) return "no listener or relay; turn one on in " + spec.names().group();
        Optional<String> failure = relay == null ? Optional.empty() : relay.unreachableReason();
        return failure.map((String reason) -> "relay unreachable (" + reason + "); " + (listener != null ? "the direct listener still works" : "no browser reaches this server until it answers")).orElse("");
    }

    /** The listener should run now but could not open; {@link #problem} says why. */
    public synchronized boolean listenerFailed() { return awake && listener == null && settings.listenerEnabled(); }

    /** The bound listener port, or -1. */
    public synchronized int listenerPort() { return listener == null ? -1 : listener.port(); }

    public synchronized boolean relayRegistered() { return relay != null && relay.isRegistered(); }

    @Override
    public synchronized void close() {
        shut();
        state = "stopped";
    }

    private void shut() {
        // Streams hear server-stopping before the ways they use close.
        if (context != null) context.streams().closeAll("server-stopping");
        if (module != null) module.close();
        if (awake) sleep();
        relayOnly.clear();
        context = null;
        module = null;
        gate = null;
        if (timers != null) timers.shutdownNow();
        timers = null;
        if (files != null) {
            files.shutdown();
            try {
                if (!files.awaitTermination(5, TimeUnit.SECONDS)) files.shutdownNow();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                files.shutdownNow();
            }
        }
        files = null;
    }
}
