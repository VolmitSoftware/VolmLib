package art.arcane.volmlib.util.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The accept loop on its own, with sockets that are never connected. */
class EditorAcceptTest {
    private final Deque<IOException> failures = new ArrayDeque<>();
    private final List<Socket> taken = new ArrayList<>();
    private final List<String> lines = new ArrayList<>();

    private Socket next() throws IOException {
        if (!failures.isEmpty()) throw failures.remove();
        return new Socket();
    }

    private void accept(int connections) { EditorListener.accept(this::next, () -> taken.size() < connections, taken::add, lines::add, Duration.ZERO); }

    @Test
    void tooManyOpenFilesDoNotEndTheListener() {
        for (int failure = 0; failure < 3; failure++) failures.add(new IOException("Too many open files"));
        accept(5);
        assertEquals(5, taken.size());
        assertEquals(List.of("Editor listener cannot take connections: Too many open files; it keeps trying"), lines);
    }

    @Test
    void theSameFailureLaterIsSaidAgain() {
        failures.add(new IOException("Too many open files"));
        accept(1);
        failures.add(new IOException("Too many open files"));
        accept(2);
        assertEquals(2, lines.size());
    }

    @Test
    void aClosedListenerEndsWithoutAWord() {
        int[] asked = {0};
        EditorListener.accept(() -> { throw new IOException("Socket closed"); }, () -> asked[0]++ == 0, taken::add, lines::add, Duration.ZERO);
        assertEquals(List.of(), lines);
    }
}
