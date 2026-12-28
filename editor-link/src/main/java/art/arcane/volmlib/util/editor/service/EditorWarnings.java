package art.arcane.volmlib.util.editor.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Console lines for what browsers are refused: one rate-limit summary per token once its burst quiets down (or after a
 * minute of steady refusals), at most once a minute; other refusals once per key and quiet time.
 */
public final class EditorWarnings {
    public static final Duration MINUTE = Duration.ofMinutes(1);
    static final Duration QUIET = Duration.ofSeconds(5), REPEAT = Duration.ofMinutes(10);
    private static final int KEYS = 1024;

    private static final class Window {
        private Instant start;
        private Instant last;
        private Instant logged = Instant.MIN;
        private int refused;
    }

    private final Consumer<String> warn;
    private final Clock clock;
    private final Map<String, Window> windows = new HashMap<>();
    private final Map<String, Instant> said = new LinkedHashMap<>();

    EditorWarnings(Consumer<String> warn, Clock clock) {
        this.warn = Objects.requireNonNull(warn);
        this.clock = Objects.requireNonNull(clock);
    }

    /** Counts one rate-limited answer to the token. */
    synchronized void limited(String tokenId) {
        Instant now = clock.instant();
        Window window = windows.computeIfAbsent(tokenId, (String id) -> new Window());
        if (window.refused == 0) window.start = now;
        window.last = now;
        window.refused++;
    }

    /** Called once a second: logs each token whose refusals quieted down or ran for a minute. {@code limits} ends the line. */
    void tick(String limits) {
        Instant now = clock.instant();
        Map<String, String> due = new LinkedHashMap<>();
        synchronized (this) {
            windows.entrySet().removeIf((Map.Entry<String, Window> entry) -> {
                Window window = entry.getValue();
                if (window.refused == 0) return window.logged.plus(MINUTE).isBefore(now);
                boolean settled = !window.last.plus(QUIET).isAfter(now) || !window.start.plus(MINUTE).isAfter(now);
                if (!settled || window.logged.plus(MINUTE).isAfter(now)) return false;
                long seconds = Math.max(1, Duration.between(window.start, now).toSeconds());
                due.put(entry.getKey(), window.refused + (window.refused == 1 ? " request" : " requests") + " refused by the rate limit in the last " + seconds + " s");
                window.refused = 0;
                window.logged = now;
                return false;
            });
        }
        due.forEach((String token, String line) -> warn.accept("Editor " + token + ": " + line + limits));
    }

    /** Logs a failure of work that repeats, the same one once in {@link #REPEAT}. */
    void failed(String line) { once("failed " + line, REPEAT, line); }

    /** Logs {@code line} unless the same key was logged within {@code quiet}. */
    public void once(String key, Duration quiet, String line) { if (due(key, quiet)) warn.accept(line); }

    /** Logs {@code line} unless {@code key} was logged within {@code quiet} or anything sharing {@code cap} within {@code capQuiet}. */
    public void once(String key, Duration quiet, String cap, Duration capQuiet, String line) { if (due(key, quiet, cap, capQuiet)) warn.accept(line); }

    /** True, and remembered, when {@code key} was not due within {@code quiet}. */
    public synchronized boolean due(String key, Duration quiet) {
        Instant now = clock.instant();
        if (recent(key, quiet, now)) return false;
        remember(key, now);
        return true;
    }

    /** {@link #due(String, Duration)} for both keys; neither is remembered unless both are due. */
    public synchronized boolean due(String key, Duration quiet, String cap, Duration capQuiet) {
        Instant now = clock.instant();
        if (recent(key, quiet, now) || recent(cap, capQuiet, now)) return false;
        remember(key, now);
        remember(cap, now);
        return true;
    }

    private boolean recent(String key, Duration quiet, Instant now) {
        Instant last = said.get(key);
        return last != null && !last.isAfter(now) && last.plus(quiet).isAfter(now);
    }

    private void remember(String key, Instant now) {
        if (said.size() >= KEYS) said.clear();
        said.put(key, now);
    }
}
