package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorRefusal;
import com.google.gson.JsonObject;
import java.util.Objects;

/** A refused editor request: an error code and the HTTP status it answers with. */
public final class EditorError extends Exception {
    /** An error code. The constants are shared by every product; a product adds its own. */
    public record Code(String wireName, int status) {
        public static final Code UNAUTHORIZED = of(EditorRefusal.Code.UNAUTHORIZED), TOKEN_REVOKED = of(EditorRefusal.Code.TOKEN_REVOKED), PAIRING_USED = of(EditorRefusal.Code.PAIRING_USED),
                PAIRING_REVOKED = of(EditorRefusal.Code.PAIRING_REVOKED), PAIRING_EXPIRED = of(EditorRefusal.Code.PAIRING_EXPIRED), COUNTER_REPLAYED = of(EditorRefusal.Code.COUNTER_REPLAYED),
                NOT_FOUND = of(EditorRefusal.Code.NOT_FOUND), INVALID_REQUEST = of(EditorRefusal.Code.INVALID_REQUEST), TOO_LARGE = of(EditorRefusal.Code.TOO_LARGE),
                RATE_LIMITED = of(EditorRefusal.Code.RATE_LIMITED), BUSY = of(EditorRefusal.Code.BUSY), INTERNAL = of(EditorRefusal.Code.INTERNAL),
                SCOPE_MISSING = new Code("scope-missing", 403), FOLDER_DENIED = new Code("folder-denied", 403), ORIGIN_NOT_ALLOWED = new Code("origin-not-allowed", 403);

        public Code {
            Objects.requireNonNull(wireName);
            if (status < 400 || status > 599) throw new IllegalArgumentException("status must be 400..599");
        }

        private static Code of(EditorRefusal.Code code) { return new Code(code.wireName(), code.status()); }
    }

    private final Code code;
    private final long retryAfterMillis;
    private final JsonObject extra;

    public EditorError(Code code, String message) { this(code, message, -1, null); }

    /** {@code retryAfterMillis} is negative for none; {@code extra} holds fields added to the error object, such as {@code scope}, or null. */
    public EditorError(Code code, String message, long retryAfterMillis, JsonObject extra) {
        super(Objects.requireNonNull(message), null, false, false);
        this.code = Objects.requireNonNull(code);
        this.retryAfterMillis = retryAfterMillis;
        this.extra = extra == null ? null : extra.deepCopy();
    }

    public static EditorError of(EditorRefusal refusal) { return new EditorError(Code.of(refusal.code()), refusal.getMessage(), refusal.retryAfterMillis(), refusal.extra()); }

    public static EditorError scopeMissing(EditorScope scope) {
        JsonObject extra = new JsonObject();
        extra.addProperty("scope", scope.wireName());
        return new EditorError(Code.SCOPE_MISSING, "This token lacks " + scope.wireName() + ".", -1, extra);
    }

    public Code code() { return code; }

    public long retryAfterMillis() { return retryAfterMillis; }

    /** A copy of the extra fields, or null. */
    public JsonObject extra() { return extra == null ? null : extra.deepCopy(); }
}
