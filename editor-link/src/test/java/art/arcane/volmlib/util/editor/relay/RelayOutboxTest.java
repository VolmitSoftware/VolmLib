package art.arcane.volmlib.util.editor.relay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class RelayOutboxTest {
    private static final int MIB = 1024 * 1024;

    private final Deque<Runnable> lane = new ArrayDeque<>();
    private final List<String> sent = new ArrayList<>();
    private final Deque<CompletableFuture<Void>> wire = new ArrayDeque<>();
    private final List<String> broken = new ArrayList<>();
    private final RelayOutbox outbox = new RelayOutbox(lane::add, (String frame) -> {
        sent.add(frame);
        CompletableFuture<Void> done = new CompletableFuture<>();
        wire.add(done);
        return done;
    }, broken::add);

    private void run() { while (!lane.isEmpty()) lane.remove().run(); }

    private void arrive() {
        wire.remove().complete(null);
        run();
    }

    @Test
    void framesGoOneAfterTheOther() {
        outbox.add("a", 1);
        outbox.add("b", 1);
        run();
        assertEquals(List.of("a"), sent);
        arrive();
        assertEquals(List.of("a", "b"), sent);
        arrive();
        outbox.add("c", 1);
        run();
        assertEquals(List.of("a", "b", "c"), sent);
        assertEquals(List.of(), broken);
    }

    @Test
    void answersNobodyTakesEndTheConnectionAtSixteenMebibytes() {
        for (int frame = 0; frame < 16; frame++) outbox.add("piece", MIB);
        run();
        assertEquals(List.of(), broken);
        outbox.add("piece", 1);
        run();
        assertEquals(List.of("send queue full"), broken);
        assertEquals(1, sent.size());
    }

    @Test
    void whatWentOutCountsNoMore() {
        for (int frame = 0; frame < 64; frame++) {
            outbox.add("piece", MIB);
            run();
            arrive();
        }
        assertEquals(64, sent.size());
        assertEquals(List.of(), broken);
    }

    @Test
    void manySmallFramesHaveALimitToo() {
        for (int frame = 0; frame < RelayOutbox.FRAMES; frame++) outbox.add("event", 1);
        run();
        assertEquals(List.of(), broken);
        outbox.add("event", 1);
        run();
        assertEquals(List.of("send queue full"), broken);
    }

    @Test
    void theLastFramesGoOutBeforeTheEnd() {
        outbox.add("event server-stopping", 1);
        outbox.add("close", 1);
        CompletableFuture<Void> finished = outbox.finish();
        outbox.add("late", 1);
        run();
        assertFalse(finished.isDone());
        arrive();
        assertFalse(finished.isDone());
        arrive();
        assertTrue(finished.isDone());
        assertEquals(List.of("event server-stopping", "close"), sent);
    }

    @Test
    void anEmptyOneIsFinishedAtOnce() { assertTrue(outbox.finish().isDone()); }

    @Test
    void aBrokenConnectionKeepsNobodyWaiting() {
        outbox.add("a", 1);
        outbox.add("b", 1);
        run();
        CompletableFuture<Void> finished = outbox.finish();
        wire.remove().completeExceptionally(new IOException("reset"));
        run();
        assertEquals(List.of("send failed: IOException: reset"), broken);
        outbox.clear();
        assertTrue(finished.isDone());
        assertEquals(List.of("a"), sent);
    }
}
