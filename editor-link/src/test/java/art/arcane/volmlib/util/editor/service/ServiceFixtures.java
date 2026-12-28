package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorIdentity;
import art.arcane.volmlib.util.editor.EditorProduct;
import art.arcane.volmlib.util.editor.EditorRefusal;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.ListenerSettings;
import art.arcane.volmlib.util.editor.relay.RelaySettings;
import art.arcane.volmlib.util.editor.transport.EditorEventSink;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import art.arcane.volmlib.util.editor.transport.EditorRequestHandler;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.BindException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** A made-up product, a host that records what it was told, and ways in that open no socket. */
final class ServiceFixtures {
    enum Scope implements EditorScope {
        READ("read", "See maps"), DRAW("draw", "Draw on maps"), DRAW_COMMANDS("draw:commands", "Draw maps that run console commands");

        private final String wireName;
        private final String words;

        Scope(String wireName, String words) {
            this.wireName = wireName;
            this.words = words;
        }

        @Override
        public String wireName() { return wireName; }

        @Override
        public String words() { return words; }
    }

    static final EditorProduct PRODUCT = new EditorProduct("Atlas", "atl_", "ATL1.", "/atlas editor pair");
    static final EditorScopes<Scope> SCOPES = new EditorScopes<>(List.of(Scope.values()), Scope.READ, Scope.DRAW_COMMANDS);
    static final EditorPermissions PERMISSIONS = new EditorPermissions("atlas.editor.pair", "atlas.editor.commands");
    static final EditorFolders FOLDERS = new EditorFolders("folders", "folder names", "shop or shop/sub", Pattern.compile("[a-z0-9_-]{1,64}(/[a-z0-9_-]{1,64}){0,7}"));
    static final EditorSpec<Scope> TOML = spec(EditorSettingNames.toml("atlas.toml", "editor"));
    static final EditorSpec<Scope> JSON = spec(EditorSettingNames.json("atlas.json", "editor"));
    static final String ORIGIN = "https://atlas.example";
    static final EditorServiceSettings SETTINGS = settings(true, true);
    static final UUID COOPER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private ServiceFixtures() {}

    static EditorSpec<Scope> spec(EditorSettingNames names) { return new EditorSpec<>(PRODUCT, "editor", SCOPES, PERMISSIONS, names, FOLDERS); }

    static EditorServiceSettings settings(boolean listener, boolean relay) { return settings(listener, relay, "127.0.0.1", 9797, "", ""); }

    static EditorServiceSettings settings(boolean listener, boolean relay, String address, int port, String advertised, String tls) {
        return new EditorServiceSettings(true, "", "https://atlas.example", listener, address, port, advertised, List.of(), tls, tls, List.of(ORIGIN), 7, 1024 * 1024, 8, 20, 10, 64, 20,
                relay, "wss://relay.example", 1, 60, 1024 * 1024, 64);
    }

    static EditorServiceSettings limits(int perSecond, int atOnce, int pairAttempts, int connections) {
        return new EditorServiceSettings(true, "", "https://atlas.example", true, "127.0.0.1", 9797, "", List.of(), "", "", List.of(ORIGIN), 7, 1024 * 1024, atOnce, perSecond, pairAttempts, connections, 20,
                true, "wss://relay.example", 1, 60, 1024 * 1024, 64);
    }

    static EditorTokens.Grant<Scope> grant(Optional<UUID> admin, List<Scope> scopes, List<String> folders) { return new EditorTokens.Grant<>("laptop", admin, scopes, folders, Duration.ofDays(7)); }

    static EditorTokens.Grant<Scope> grant() { return grant(Optional.of(COOPER), SCOPES.defaults(), List.of()); }

    static final class Host implements EditorHost {
        final List<String> logs = new CopyOnWriteArrayList<>();
        final List<String> warnings = new CopyOnWriteArrayList<>();
        final List<String> notices = new CopyOnWriteArrayList<>();
        final Map<String, Admin> permissions = new ConcurrentHashMap<>();
        volatile Optional<Executor> files = Optional.empty();
        volatile String minecraft = "26.3";

        @Override
        public String platform() { return "paper"; }

        @Override
        public String minecraftVersion() { return minecraft; }

        @Override
        public String version() { return "3.3.0"; }

        @Override
        public String serverName() { return "Twin Peaks"; }

        @Override
        public String playerName(UUID player) { return "Cooper"; }

        @Override
        public void log(String line) { logs.add(line); }

        @Override
        public void warn(String line) { warnings.add(line); }

        @Override
        public void permission(UUID player, String node, Consumer<Admin> result) { result.accept(permissions.getOrDefault(node, Admin.ADMIN)); }

        @Override
        public void notice(Optional<UUID> player, String line) { notices.add(line); }

        @Override
        public Optional<Executor> files() { return files; }
    }

    /** Writes down what it is told in place of notices. */
    static final class Reports implements EditorReports<Scope> {
        final List<String> lines = new CopyOnWriteArrayList<>();

        @Override
        public void paired(EditorTokens.Token<Scope> token, String address) { lines.add("paired " + token.label() + " from " + address); }

        @Override
        public void unpaired(String tokenId, EditorRefusal.Code code, String address) { lines.add("unpaired " + tokenId + " " + code.wireName() + " from " + address); }

        @Override
        public void refused(EditorTokens.Open<Scope> link, String why) { lines.add("refused " + link.tokenId() + ": " + why); }

        @Override
        public void revoked(EditorTokens.Token<Scope> token, String cause, Optional<String> address) { lines.add("revoked " + token.label() + " " + cause + address.map((String from) -> " " + from).orElse("")); }

        @Override
        public void commandsDropped(EditorTokens.Token<Scope> token, String cause) { lines.add("dropped " + token.label() + " " + cause); }
    }

    /** One read route, one counted route, and a slow one that answers when told. */
    static final class Module implements EditorModule<Scope> {
        final EditorContext<Scope> context;
        final List<String> seen = new CopyOnWriteArrayList<>();
        final List<CompletableFuture<EditorResponse>> slow = new CopyOnWriteArrayList<>();
        volatile Runnable whileOpening = () -> {};
        volatile Runnable whileTicking = () -> {};
        volatile Reports reports;

        Module(EditorContext<Scope> context) { this.context = context; }

        @Override
        public Optional<EditorRoute<Scope>> route(String method, String[] segments) {
            return Optional.ofNullable(switch (method + " " + String.join("/", segments)) {
                case "GET maps" -> EditorRoute.of(Scope.READ, (EditorRequest request, EditorTokens.Token<Scope> token) -> context.files(token, (EditorTokens.Token<Scope> now) -> ok("maps")));
                case "GET slow" -> EditorRoute.of(Scope.READ, (EditorRequest request, EditorTokens.Token<Scope> token) -> {
                    CompletableFuture<EditorResponse> answer = new CompletableFuture<>();
                    slow.add(answer);
                    return answer;
                });
                case "GET broken" -> EditorRoute.of(Scope.READ, (EditorRequest request, EditorTokens.Token<Scope> token) -> context.files(token, (EditorTokens.Token<Scope> now) -> { throw new IOException("disk gone"); }));
                case "GET fatal" -> EditorRoute.of(Scope.READ, (EditorRequest request, EditorTokens.Token<Scope> token) -> { throw new NoClassDefFoundError("Maps"); });
                case "GET fatal/files" -> EditorRoute.of(Scope.READ, (EditorRequest request, EditorTokens.Token<Scope> token) -> context.files(token, (EditorTokens.Token<Scope> now) -> { throw new OutOfMemoryError("heap"); }));
                case "POST maps" -> EditorRoute.counted(Scope.DRAW, (EditorRequest request, EditorTokens.Token<Scope> token) -> CompletableFuture.completedFuture(ok("drawn")));
                default -> null;
            });
        }

        static EditorResponse ok(String what) {
            JsonObject body = new JsonObject();
            body.addProperty("did", what);
            return EditorResponse.json(200, body);
        }

        @Override
        public EditorStreams.Feed stream(EditorRequest request, EditorTokens.Token<Scope> token, JsonObject open) {
            open.addProperty("maps", 2);
            whileOpening.run();
            return EditorStreams.Feed.ALL;
        }

        @Override
        public void settings(EditorServiceSettings next) { seen.add("settings"); }

        @Override
        public void tick() {
            seen.add("tick");
            whileTicking.run();
        }

        @Override
        public Optional<EditorReports<Scope>> reports() { return Optional.ofNullable(reports); }

        @Override
        public void ended(String tokenId) { seen.add("ended " + tokenId); }

        @Override
        public void idle() { seen.add("idle"); }

        @Override
        public void close() { seen.add("close"); }
    }

    static class Sink implements EditorEventSink {
        final List<JsonObject> frames = new CopyOnWriteArrayList<>();
        volatile boolean closed;

        @Override
        public boolean send(JsonObject event) {
            if (closed) return false;
            frames.add(event);
            return true;
        }

        @Override
        public void close() { closed = true; }

        List<String> types() { return frames.stream().map((JsonObject frame) -> frame.get("type").getAsString()).toList(); }
    }

    /** Ways that record what was asked and open nothing. */
    static final class Ways implements EditorWays {
        final List<String> calls = new ArrayList<>();
        volatile EditorRequestHandler handler;
        volatile boolean portTaken;
        volatile boolean registered = true;
        volatile Optional<String> unreachable = Optional.empty();
        volatile ListenerSettings listening;

        @Override
        public synchronized Listener listen(ListenerSettings settings, EditorRequestHandler handler) throws IOException {
            calls.add("listen " + settings.listenAddress() + ":" + settings.port());
            if (portTaken) throw new BindException("Address already in use");
            this.handler = handler;
            listening = settings;
            return new Listener() {
                @Override
                public int port() { return settings.port() == 0 ? 50123 : settings.port(); }

                @Override
                public String describe() { return "listener " + settings.listenAddress() + ":" + port() + " (http) 0/64 connections"; }

                @Override
                public void settings(ListenerSettings next) {
                    calls.add("listener settings");
                    listening = next;
                }

                @Override
                public void close() { calls.add("listener closed"); }
            };
        }

        @Override
        public synchronized Relay dial(RelaySettings settings, EditorIdentity identity, EditorRequestHandler handler) {
            calls.add("dial " + settings.url());
            this.handler = handler;
            return new Relay() {
                @Override
                public boolean isRegistered() { return registered; }

                @Override
                public Optional<String> unreachableReason() { return unreachable; }

                @Override
                public void close() { calls.add("relay closed"); }
            };
        }
    }
}
