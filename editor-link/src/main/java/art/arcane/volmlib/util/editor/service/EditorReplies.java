package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorProduct;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Error bodies with retry hints, header merging, the query string, the caller's address and the fields of a body. */
public final class EditorReplies {
    private EditorReplies() {}

    /** The {@code error} object of a refusal. */
    public static JsonObject detail(EditorError error) {
        JsonObject detail = new JsonObject();
        detail.addProperty("code", error.code().wireName());
        String message = error.getMessage().isBlank() ? error.code().wireName() : error.getMessage();
        detail.addProperty("message", message.length() > 2048 ? message.substring(0, 2048) : message);
        if (error.retryAfterMillis() >= 0) detail.addProperty("retryAfterMillis", error.retryAfterMillis());
        JsonObject extra = error.extra();
        if (extra != null) for (Map.Entry<String, JsonElement> field : extra.entrySet()) detail.add(field.getKey(), field.getValue());
        return detail;
    }

    public static EditorResponse error(EditorError error) {
        JsonObject body = new JsonObject();
        body.add("error", detail(error));
        Map<String, String> headers = error.retryAfterMillis() >= 0 ? Map.of("Retry-After", Long.toString(Math.max(1, (error.retryAfterMillis() + 999) / 1000))) : Map.of();
        return new EditorResponse(error.code().status(), headers, Optional.of(body));
    }

    public static EditorResponse empty(int status) { return new EditorResponse(status, Map.of(), Optional.empty()); }

    public static EditorResponse withHeaders(EditorResponse response, Map<String, String> extra) {
        if (extra.isEmpty()) return response;
        Map<String, String> merged = new LinkedHashMap<>(response.headers());
        merged.putAll(extra);
        return new EditorResponse(response.status(), merged, response.body());
    }

    public static JsonArray strings(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    /** The decoded query string; repeated keys keep the first value. */
    public static Map<String, String> query(EditorRequest request) throws EditorError {
        Map<String, String> query = new LinkedHashMap<>();
        int question = request.path().indexOf('?');
        if (question < 0) return query;
        for (String pair : request.path().substring(question + 1).split("&")) {
            if (pair.isEmpty()) continue;
            int equals = pair.indexOf('=');
            try {
                String key = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
                query.putIfAbsent(key, equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException invalid) {
                throw new EditorError(EditorError.Code.INVALID_REQUEST, "The query string is not URL encoded.");
            }
        }
        return query;
    }

    /**
     * The browser's address: the socket's on the direct path, where the listener drops any copy of the peer header a client
     * sends, and the relay's {@code X-Forwarded-For} on the relay.
     */
    public static String address(EditorProduct product, EditorRequest request) {
        String value = request.transport() == EditorRequest.Transport.DIRECT ? request.header(product.peerHeader()).orElse("unknown")
                : request.header("X-Forwarded-For").map((String list) -> list.split(",")[0].strip()).orElse("relay");
        return EditorNotices.printable(value.length() > 64 ? value.substring(0, 64) : value);
    }

    /** The request's JSON object body. */
    public static JsonObject body(EditorRequest request) throws EditorError {
        JsonElement body = request.body().orElseThrow(() -> new EditorError(EditorError.Code.INVALID_REQUEST, "This request needs a JSON body."));
        if (!body.isJsonObject()) throw new EditorError(EditorError.Code.INVALID_REQUEST, "The body must be one JSON object.");
        return body.getAsJsonObject();
    }

    /** Refuses fields outside {@code allowed}. */
    public static void fields(JsonObject object, Set<String> allowed) throws EditorError {
        for (String key : object.keySet()) if (!allowed.contains(key)) throw new EditorError(EditorError.Code.INVALID_REQUEST, "Unknown field " + key + ".");
    }

    public static String string(JsonObject object, String field, Pattern pattern) throws EditorError {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || !pattern.matcher(value.getAsString()).matches())
            throw new EditorError(EditorError.Code.INVALID_REQUEST, field + " is missing or malformed.");
        return value.getAsString();
    }
}
