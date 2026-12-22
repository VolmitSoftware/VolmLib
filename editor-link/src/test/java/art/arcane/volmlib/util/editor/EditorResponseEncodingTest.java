package art.arcane.volmlib.util.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import art.arcane.volmlib.util.editor.transport.EditorResponse;
import com.google.gson.JsonObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** The bytes the direct listener writes for an answer. */
class EditorResponseEncodingTest {
    private record Wire(String head, byte[] body) {
        static Wire of(EditorResponse response) throws IOException {
            byte[] bytes = EditorListener.encode(response, false);
            int end = new String(bytes, StandardCharsets.ISO_8859_1).indexOf("\r\n\r\n");
            return new Wire(new String(bytes, 0, end, StandardCharsets.ISO_8859_1), Arrays.copyOfRange(bytes, end + 4, bytes.length));
        }
    }

    private static JsonObject document() {
        JsonObject document = new JsonObject();
        document.addProperty("pad", "stone".repeat(400));
        return document;
    }

    @Test
    void encode_markedGzip_compressesTheBodyAndCountsTheCompressedBytes() throws IOException {
        Wire wire = Wire.of(new EditorResponse(200, Map.of("Content-Encoding", "gzip"), Optional.of(document())));
        assertTrue(wire.head().contains("\r\nContent-Encoding: gzip"), wire.head());
        assertTrue(wire.head().contains("\r\nContent-Length: " + wire.body().length + "\r\n"), wire.head());
        assertTrue(wire.body().length < 200, wire.body().length + " bytes");
        try (GZIPInputStream unpacked = new GZIPInputStream(new ByteArrayInputStream(wire.body()))) {
            assertEquals(document(), StrictJson.object(new String(unpacked.readAllBytes(), StandardCharsets.UTF_8)));
        }
    }

    @Test
    void encode_unmarked_writesPlainJson() throws IOException {
        Wire wire = Wire.of(EditorResponse.json(200, document()));
        assertFalse(wire.head().contains("Content-Encoding"), wire.head());
        assertEquals(document(), StrictJson.object(new String(wire.body(), StandardCharsets.UTF_8)));
    }
}
