package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.transport.EditorEventSink;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * The open streams of {@code GET /v1/events}. {@link #tick}, called at the frame rate, sends each stream at most one frame;
 * a stream that falls {@link #QUEUE_LIMIT} frames behind is closed with reason {@code limit}.
 */
public final class EditorStreams {
    public static final int QUEUE_LIMIT = 256;

    /** What one stream makes of the published events. Every method runs under this object's lock and may not call back into it. */
    public interface Feed {
        /** Sends every event as it is. */
        Feed ALL = JsonObject::deepCopy;

        /** The frame this stream queues for the event, or null when it has none or keeps it for {@link #next}. */
        JsonObject take(JsonObject event);

        /** The next frame made of what {@link #take} kept, once the queue is empty; null for none. */
        default JsonObject next() { return null; }

        /** The stream is gone; called once. */
        default void closed() {}
    }

    private static final class Stream {
        private final String tokenId;
        private final EditorEventSink sink;
        private final Deque<JsonObject> queue = new ArrayDeque<>();
        /** Events published before {@link Opening#ready}; null after. */
        private List<JsonObject> early = new ArrayList<>();
        private Feed feed;
        private boolean gone;

        private Stream(String tokenId, EditorEventSink sink) {
            this.tokenId = tokenId;
            this.sink = sink;
        }
    }

    /**
     * A stream whose first frame is not made yet. Events published from now on reach it after that frame, so whatever the
     * frame leaves out follows.
     */
    public final class Opening {
        private final Stream stream;

        private Opening(Stream stream) { this.stream = stream; }

        /** Queues the first frame, then what was published since. */
        public void ready(JsonObject first, Feed feed) {
            synchronized (EditorStreams.this) {
                stream.feed = Objects.requireNonNull(feed);
                if (stream.gone) {
                    feed.closed();
                    return;
                }
                stream.queue.addLast(first.deepCopy());
                List<JsonObject> early = stream.early;
                stream.early = null;
                for (JsonObject event : early) offer(stream, event);
            }
        }

        /** Drops the stream, for a browser that went away or was refused. */
        public void remove() { EditorStreams.this.remove(stream); }
    }

    private final List<Stream> streams = new ArrayList<>();

    /** Registers an authenticated stream, which sends nothing before {@link Opening#ready}. */
    public synchronized Opening open(String tokenId, EditorEventSink sink) {
        Stream stream = new Stream(Objects.requireNonNull(tokenId), Objects.requireNonNull(sink));
        streams.add(stream);
        return new Opening(stream);
    }

    private synchronized void remove(Stream stream) { if (streams.remove(stream)) gone(stream); }

    private static void gone(Stream stream) {
        stream.gone = true;
        if (stream.feed != null) stream.feed.closed();
    }

    public synchronized int open() { return streams.size(); }

    public synchronized int open(String tokenId) { return (int) streams.stream().filter((Stream stream) -> stream.tokenId.equals(tokenId)).count(); }

    /** Offers an event to every stream. */
    public synchronized void publish(JsonObject event) {
        Objects.requireNonNull(event);
        for (Stream stream : streams) {
            if (stream.early == null) offer(stream, event);
            else if (stream.early.size() < QUEUE_LIMIT) stream.early.add(event.deepCopy());
            else late(stream);
        }
    }

    private void offer(Stream stream, JsonObject event) {
        JsonObject frame = stream.feed.take(event);
        if (frame == null) return;
        if (stream.queue.size() >= QUEUE_LIMIT) late(stream);
        else stream.queue.addLast(frame);
    }

    /** Sends a {@code closing} frame to the token's streams and closes them. */
    public void close(String tokenId, String reason) { closeWhere((Stream stream) -> stream.tokenId.equals(tokenId), reason); }

    public void closeAll(String reason) { closeWhere((Stream stream) -> true, reason); }

    // The sink may block, so a late stream closes on its own thread and not under the lock.
    private void late(Stream stream) { Thread.ofVirtual().start(() -> closeWhere((Stream candidate) -> candidate == stream, "limit")); }

    private void closeWhere(Predicate<Stream> which, String reason) {
        List<Stream> closing;
        synchronized (this) {
            closing = streams.stream().filter(which).toList();
            streams.removeAll(closing);
            closing.forEach(EditorStreams::gone);
        }
        JsonObject frame = new JsonObject();
        frame.addProperty("type", "closing");
        frame.addProperty("reason", reason);
        for (Stream stream : closing) {
            stream.sink.send(frame.deepCopy());
            stream.sink.close();
        }
    }

    /** Sends at most one frame per stream: the oldest queued one, else the feed's next. */
    void tick() {
        List<Map.Entry<Stream, JsonObject>> sends = new ArrayList<>();
        synchronized (this) {
            for (Stream stream : streams) {
                if (stream.early != null) continue;
                JsonObject next = stream.queue.pollFirst();
                if (next == null) next = stream.feed.next();
                if (next != null) sends.add(Map.entry(stream, next));
            }
        }
        for (Map.Entry<Stream, JsonObject> send : sends) if (!send.getKey().sink.send(send.getValue())) remove(send.getKey());
    }
}
