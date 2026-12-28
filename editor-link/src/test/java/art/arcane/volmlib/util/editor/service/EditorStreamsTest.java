package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import art.arcane.volmlib.util.editor.service.ServiceFixtures.Sink;
import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditorStreamsTest {
    private final EditorStreams streams = new EditorStreams();

    private static JsonObject frame(String type) {
        JsonObject frame = new JsonObject();
        frame.addProperty("type", type);
        return frame;
    }

    private Sink open(String token, EditorStreams.Feed feed) {
        Sink sink = new Sink();
        streams.open(token, sink).ready(frame("open"), feed);
        return sink;
    }

    private void drain() { for (int tick = 0; tick < 8; tick++) streams.tick(); }

    @Test
    void oneFrameGoesOutEachTickInOrder() {
        Sink sink = open("tok_a", EditorStreams.Feed.ALL);
        streams.publish(frame("one"));
        streams.publish(frame("two"));
        streams.tick();
        assertEquals(List.of("open"), sink.types());
        drain();
        assertEquals(List.of("open", "one", "two"), sink.types());
    }

    @Test
    void aFeedLeavesEventsOutAndMergesOthersIntoOneFrame() {
        int[] kept = {0};
        Sink sink = open("tok_a", new EditorStreams.Feed() {
            @Override
            public JsonObject take(JsonObject event) {
                if (event.get("type").getAsString().equals("count")) kept[0]++;
                return event.get("type").getAsString().equals("plain") ? event : null;
            }

            @Override
            public JsonObject next() {
                if (kept[0] == 0) return null;
                JsonObject counted = frame("counted");
                counted.addProperty("n", kept[0]);
                kept[0] = 0;
                return counted;
            }
        });
        for (String type : List.of("count", "hidden", "count", "plain", "count")) streams.publish(frame(type));
        drain();
        assertEquals(List.of("open", "plain", "counted"), sink.types());
        assertEquals(3, sink.frames.getLast().get("n").getAsInt());
    }

    @Test
    void whatIsPublishedWhileAStreamOpensFollowsItsFirstFrame() {
        Sink sink = new Sink();
        EditorStreams.Opening opening = streams.open("tok_a", sink);
        streams.publish(frame("early"));
        drain();
        assertEquals(List.of(), sink.types());
        opening.ready(frame("open"), EditorStreams.Feed.ALL);
        drain();
        assertEquals(List.of("open", "early"), sink.types());
    }

    @Test
    void aTokensStreamsCloseWithTheReason() {
        Sink first = open("tok_a", EditorStreams.Feed.ALL), second = open("tok_a", EditorStreams.Feed.ALL), other = open("tok_b", EditorStreams.Feed.ALL);
        assertEquals(2, streams.open("tok_a"));
        streams.close("tok_a", "token-revoked");
        assertTrue(first.closed && second.closed);
        assertFalse(other.closed);
        assertEquals("{\"type\":\"closing\",\"reason\":\"token-revoked\"}", first.frames.getLast().toString());
        assertEquals(1, streams.open());
        streams.closeAll("server-stopping");
        assertEquals(0, streams.open());
    }

    @Test
    void aFeedHearsOnceThatItsStreamIsGone() {
        int[] closed = {0};
        EditorStreams.Feed feed = new EditorStreams.Feed() {
            @Override
            public JsonObject take(JsonObject event) { return event; }

            @Override
            public void closed() { closed[0]++; }
        };
        open("tok_a", feed);
        streams.close("tok_a", "token-revoked");
        streams.closeAll("server-stopping");
        assertEquals(1, closed[0]);
        open("tok_b", feed).closed = true;
        streams.tick();
        assertEquals(2, closed[0]);
        EditorStreams.Opening opening = streams.open("tok_c", new Sink());
        opening.remove();
        opening.ready(frame("open"), feed);
        assertEquals(3, closed[0]);
        assertEquals(0, streams.open());
    }

    @Test
    void aStreamThatFallsBehindIsClosedAndAGoneOneForgotten() throws InterruptedException {
        Sink slow = open("tok_a", EditorStreams.Feed.ALL);
        for (int event = 0; event < EditorStreams.QUEUE_LIMIT; event++) streams.publish(frame("event"));
        for (int wait = 0; wait < 500 && !slow.closed; wait++) Thread.sleep(10);
        assertEquals("limit", slow.frames.getLast().get("reason").getAsString());
        Sink gone = open("tok_b", EditorStreams.Feed.ALL);
        gone.closed = true;
        streams.tick();
        assertEquals(0, streams.open());
    }
}
