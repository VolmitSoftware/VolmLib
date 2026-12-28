package art.arcane.volmlib.util.editor.relay;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The frames on their way to the relay: one is sent at a time, in order. A relay that takes them slower than they come
 * breaks the connection at either limit, so answers nobody receives do not fill the server's memory.
 */
final class RelayOutbox {
    static final int FRAMES = 1024, BYTES = 16 * 1024 * 1024;

    private record Frame(String text, int bytes) {}

    private final Executor lane;
    private final Function<String, CompletionStage<?>> wire;
    private final Consumer<String> broken;
    /** The frame being sent stays first until it went out, so both limits count it. */
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final CompletableFuture<Void> finished = new CompletableFuture<>();
    private long bytes;
    private boolean closed;

    /** {@code wire} sends one frame and completes once it went out; {@code broken} hears on the lane why nothing more can. */
    RelayOutbox(Executor lane, Function<String, CompletionStage<?>> wire, Consumer<String> broken) {
        this.lane = Objects.requireNonNull(lane);
        this.wire = Objects.requireNonNull(wire);
        this.broken = Objects.requireNonNull(broken);
    }

    void add(String text, int size) {
        synchronized (this) {
            if (closed) return;
            if (frames.size() >= FRAMES || !frames.isEmpty() && bytes + size > BYTES) {
                closed = true;
                lane.execute(() -> broken.accept("send queue full"));
                return;
            }
            frames.add(new Frame(text, size));
            bytes += size;
            if (frames.size() > 1) return;
        }
        lane.execute(this::send);
    }

    /** Takes no more frames; the future completes when the last one went out or the connection ended. */
    synchronized CompletableFuture<Void> finish() {
        closed = true;
        if (frames.isEmpty()) finished.complete(null);
        return finished;
    }

    /** The connection ended: drops what waits. */
    synchronized void clear() {
        closed = true;
        frames.clear();
        finished.complete(null);
    }

    private void send() {
        Frame next;
        synchronized (this) { next = frames.peek(); }
        if (next == null) return;
        wire.apply(next.text()).whenCompleteAsync((Object sent, Throwable failure) -> {
            if (failure != null) broken.accept("send failed: " + EditorRelayClient.reason(failure));
            else sent();
        }, lane);
    }

    private void sent() {
        synchronized (this) {
            Frame out = frames.poll();
            if (out != null) bytes -= out.bytes();
            if (frames.isEmpty()) {
                if (closed) finished.complete(null);
                return;
            }
        }
        send();
    }
}
