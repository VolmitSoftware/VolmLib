package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.StrictJson;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** The layout of {@code tokens.json}; its {@code ended} entries say whether a token expired or was revoked. */
public final class EditorTokenFormat<S extends EditorScope> implements EditorTokens.Format<S> {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private final EditorScopes<S> known;

    public EditorTokenFormat(EditorScopes<S> known) { this.known = Objects.requireNonNull(known); }

    @Override
    public EditorTokens.Stored<S> decode(String json) throws IOException {
        JsonObject saved = StrictJson.object(json);
        List<EditorTokens.Token<S>> tokens = new ArrayList<>();
        for (JsonElement element : need(saved, "tokens").getAsJsonArray()) {
            JsonObject entry = element.getAsJsonObject();
            List<S> scopes = new ArrayList<>();
            for (JsonElement scope : need(entry, "scopes").getAsJsonArray()) scopes.add(known.parse(scope.getAsString()).orElseThrow(() -> new IllegalArgumentException("unknown scope " + scope)));
            List<String> folders = new ArrayList<>();
            for (JsonElement folder : need(entry, "folders").getAsJsonArray()) folders.add(folder.getAsString());
            Instant created = Instant.parse(need(entry, "created").getAsString());
            tokens.add(new EditorTokens.Token<>(need(entry, "id").getAsString(), need(entry, "hash").getAsString(), need(entry, "label").getAsString(),
                    optional(entry, "admin").map(UUID::fromString), scopes, folders, created, Instant.parse(need(entry, "expires").getAsString()),
                    Duration.ofSeconds(need(entry, "lifetimeSeconds").getAsLong()), optional(entry, "lastUsed").map(Instant::parse), need(entry, "counter").getAsLong(),
                    optional(entry, "client"), optional(entry, "adminChecked").map(Instant::parse).orElse(created)));
        }
        List<EditorTokens.Ended> ended = new ArrayList<>();
        if (saved.has("ended")) {
            for (JsonElement element : need(saved, "ended").getAsJsonArray()) {
                JsonObject entry = element.getAsJsonObject();
                ended.add(new EditorTokens.Ended(need(entry, "id").getAsString(), Instant.parse(need(entry, "expires").getAsString()), need(entry, "expired").getAsBoolean()));
            }
        }
        return new EditorTokens.Stored<>(tokens, ended);
    }

    @Override
    public String encode(EditorTokens.Stored<S> stored) {
        JsonObject saved = new JsonObject();
        saved.addProperty("schemaVersion", 1);
        JsonArray list = new JsonArray();
        for (EditorTokens.Token<S> token : stored.tokens()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", token.id());
            entry.addProperty("hash", token.hash());
            entry.addProperty("label", token.label());
            token.admin().ifPresent((UUID admin) -> entry.addProperty("admin", admin.toString()));
            entry.add("scopes", EditorScopes.json(token.scopes()));
            entry.add("folders", EditorReplies.strings(token.folders()));
            entry.addProperty("created", token.created().toString());
            entry.addProperty("expires", token.expires().toString());
            entry.addProperty("lifetimeSeconds", token.lifetime().toSeconds());
            token.lastUsed().ifPresent((Instant used) -> entry.addProperty("lastUsed", used.toString()));
            entry.addProperty("counter", token.counter());
            token.client().ifPresent((String client) -> entry.addProperty("client", client));
            entry.addProperty("adminChecked", token.adminChecked().toString());
            list.add(entry);
        }
        saved.add("tokens", list);
        JsonArray gone = new JsonArray();
        for (EditorTokens.Ended end : stored.ended()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", end.id());
            entry.addProperty("expires", end.expires().toString());
            entry.addProperty("expired", end.expired());
            gone.add(entry);
        }
        saved.add("ended", gone);
        return GSON.toJson(saved) + "\n";
    }

    private static JsonElement need(JsonObject entry, String key) {
        JsonElement value = entry.get(key);
        if (value == null) throw new IllegalArgumentException(key + " is missing");
        return value;
    }

    private static Optional<String> optional(JsonObject entry, String key) {
        JsonElement value = entry.get(key);
        return value == null || value.isJsonNull() ? Optional.empty() : Optional.of(value.getAsString());
    }
}
