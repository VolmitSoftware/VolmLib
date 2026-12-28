package art.arcane.volmlib.util.editor.service;

import static art.arcane.volmlib.util.editor.service.ServiceFixtures.COOPER;
import static art.arcane.volmlib.util.editor.service.ServiceFixtures.ORIGIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import art.arcane.volmlib.util.editor.DurableFiles;
import art.arcane.volmlib.util.editor.EditorFixtures;
import art.arcane.volmlib.util.editor.EditorFixtures.MutableClock;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Host;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Module;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Scope;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Sink;
import art.arcane.volmlib.util.editor.transport.EditorEventStream;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import art.arcane.volmlib.util.editor.transport.EditorRequest.Transport;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorGateTest {
    private static final String CHALLENGE = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8";

    @TempDir Path data;
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-27T10:00:00Z"));
    private final Host host = new Host();
    private final Deque<Runnable> waiting = new ArrayDeque<>();
    private boolean hold;
    private boolean full;
    private EditorContext<Scope> context;
    private Module module;
    private EditorGate<Scope> gate;

    @BeforeEach
    void open() throws IOException { open(ServiceFixtures.SETTINGS); }

    private void open(EditorServiceSettings settings) throws IOException {
        context = new EditorContext<>(ServiceFixtures.TOML, host, data, settings, DurableFiles::replace, clock, this::lane, (Duration delay, Runnable task) -> {});
        module = new Module(context);
        gate = new EditorGate<>(context, module);
    }

    private void lane(Runnable task) {
        if (full) throw new RejectedExecutionException();
        if (hold) waiting.add(task);
        else task.run();
    }

    private static EditorRequest request(Transport transport, String method, String path, Map<String, String> headers, JsonElement body) {
        return new EditorRequest(transport, method, path, headers, Optional.ofNullable(body));
    }

    private EditorResponse direct(String method, String path, String token, Map<String, String> headers, JsonElement body) {
        Map<String, String> all = new HashMap<>(Map.of("Origin", ORIGIN, "X-Atlas-Peer", "10.0.0.7"));
        if (token != null) all.put("Authorization", "Bearer " + token);
        all.putAll(headers);
        return gate.handle(request(Transport.DIRECT, method, path, all, body)).toCompletableFuture().join();
    }

    private EditorResponse get(String path, String token) { return direct("GET", path, token, Map.of(), null); }

    private EditorResponse draw(String token, String counter) { return direct("POST", "/v1/maps", token, counter == null ? Map.of() : Map.of("X-Atlas-Counter", counter), new JsonObject()); }

    private static JsonObject body(EditorResponse response) { return response.body().orElseThrow().getAsJsonObject(); }

    private static String code(EditorResponse response) { return body(response).getAsJsonObject("error").get("code").getAsString(); }

    private static String message(EditorResponse response) { return body(response).getAsJsonObject("error").get("message").getAsString(); }

    private static JsonObject exchange(String tokenId, String secret) {
        JsonObject body = new JsonObject();
        body.addProperty("tokenId", tokenId);
        body.addProperty("secret", secret);
        body.addProperty("client", "Chrome on macOS");
        return body;
    }

    private EditorResponse exchange(EditorTokens.Pairing<Scope> link) { return direct("POST", "/v1/pair", null, Map.of(), exchange(link.tokenId(), link.secret())); }

    private String pair(EditorTokens.Grant<Scope> grant) { return body(exchange(context.tokens().pair(grant))).get("token").getAsString(); }

    private String pair() { return pair(ServiceFixtures.grant()); }

    private EditorEventStream stream(String token, Sink sink) {
        return gate.openEvents(request(Transport.DIRECT, "GET", "/v1/events", Map.of("Origin", ORIGIN, "X-Atlas-Peer", "10.0.0.7", "Authorization", "Bearer " + token), null), sink)
                .toCompletableFuture().join();
    }

    @Test
    void helloNamesTheServer() {
        JsonObject hello = body(get("/v1/hello", null));
        assertEquals("{\"protocol\":1,\"protocols\":[1],\"fingerprint\":\"" + context.identity().fingerprint()
                + "\",\"atlas\":\"3.3.0\",\"platform\":\"paper\",\"minecraft\":\"26.3\",\"serverName\":\"Twin Peaks\"}", hello.toString());
    }

    @Test
    void helloNamesTheReleaseHoweverTheServerDecoratesIt() {
        for (List<String> version : List.of(List.of("26.3.build.278-main", "26.3"), List.of("26.1.2-R0.1-SNAPSHOT", "26.1.2"), List.of("26w14a", "0.0"))) {
            host.minecraft = version.getFirst();
            assertEquals(version.getLast(), body(get("/v1/hello", null)).get("minecraft").getAsString());
        }
    }

    @Test
    void aChallengedHelloProvesTheServerKeyOnTheDirectPathOnly() throws Exception {
        EditorResponse direct = direct("GET", "/v1/hello", null, Map.of("X-Atlas-Challenge", CHALLENGE), null);
        String key = direct.headers().get("X-Atlas-Server-Key");
        assertEquals(context.identity().serverKey(), key);
        assertTrue(EditorFixtures.verifies(key, "atlas-editor-proof/1 " + CHALLENGE, direct.headers().get("X-Atlas-Proof")));
        // The relay client signs relayed answers itself.
        EditorResponse relayed = gate.handle(request(Transport.RELAY, "GET", "/v1/hello", Map.of("X-Atlas-Challenge", CHALLENGE), null)).toCompletableFuture().join();
        assertFalse(relayed.headers().containsKey("X-Atlas-Proof"));
        assertFalse(direct("GET", "/v1/hello", null, Map.of("X-Atlas-Challenge", "short"), null).headers().containsKey("X-Atlas-Proof"));
    }

    @Test
    void aLinkPairsOnceAndTellsWhoPaired() {
        EditorTokens.Pairing<Scope> link = context.tokens().pair(ServiceFixtures.grant(Optional.of(COOPER), ServiceFixtures.SCOPES.defaults(), List.of("shop")));
        JsonObject answer = body(exchange(link));
        assertTrue(answer.get("token").getAsString().startsWith("atl_" + link.tokenId() + "."));
        assertEquals("[\"read\",\"draw\"]", answer.get("scopes").toString());
        assertEquals("[\"shop\"]", answer.get("folders").toString());
        assertEquals("2027-01-03T10:00:00Z", answer.get("expiresAt").getAsString());
        assertEquals(604800, answer.get("lifetimeSeconds").getAsLong());
        assertEquals(0, answer.get("counter").getAsLong());
        assertEquals(COOPER.toString(), answer.get("admin").getAsString());
        String line = "Cooper's editor paired as " + link.tokenId() + " (laptop) from Chrome on macOS";
        assertEquals(List.of("Editor " + line), host.logs);
        assertEquals(List.of(line), host.notices);

        EditorResponse again = exchange(link);
        assertEquals(401, again.status());
        assertEquals("pairing-used", code(again));
        assertEquals(List.of("Editor pairing from 10.0.0.7 failed: the link was already used"), host.warnings);
    }

    @Test
    void anExpiredLinkTellsThePlayerWhoMadeIt() {
        EditorTokens.Pairing<Scope> link = context.tokens().pair(ServiceFixtures.grant());
        clock.advance(Duration.ofMinutes(10));
        EditorResponse late = exchange(link);
        assertEquals(410, late.status());
        assertEquals("pairing-expired", code(late));
        assertEquals(List.of("Editor pairing " + link.tokenId() + " failed: the link expired before it was opened; run /atlas editor pair again"), host.warnings);
        assertEquals(List.of("Cooper's editor could not pair: the link expired; make a new one"), host.notices);
    }

    @Test
    void pairingRefusesUnknownFieldsAndMalformedSecrets() {
        JsonObject extra = exchange("tok_Ab3dEf6hIj9kLm2n", CHALLENGE);
        extra.addProperty("folder", "shop");
        assertEquals("Unknown field folder.", message(direct("POST", "/v1/pair", null, Map.of(), extra)));
        assertEquals("secret is missing or malformed.", message(direct("POST", "/v1/pair", null, Map.of(), exchange("tok_Ab3dEf6hIj9kLm2n", "short"))));
        assertEquals("This request needs a JSON body.", message(direct("POST", "/v1/pair", null, Map.of(), null)));
    }

    @Test
    void pairingPastTheLimitSaysHowLongToWait() throws IOException {
        open(ServiceFixtures.limits(20, 8, 2, 64));
        for (int attempt = 0; attempt < 2; attempt++) assertEquals("pairing-invalid", code(direct("POST", "/v1/pair", null, Map.of(), exchange("tok_Ab3dEf6hIj9kLm2n", CHALLENGE))));
        EditorResponse limited = direct("POST", "/v1/pair", null, Map.of(), exchange("tok_Ab3dEf6hIj9kLm2n", CHALLENGE));
        assertEquals(429, limited.status());
        assertEquals("60", limited.headers().get("Retry-After"));
    }

    @Test
    void aForeignOriginIsRefusedReadablyLoggedAndToldToWhoHasALinkOpen() {
        EditorTokens.Pairing<Scope> link = context.tokens().pair(ServiceFixtures.grant());
        EditorResponse refused = direct("GET", "/v1/hello", null, Map.of("Origin", "https://evil.example"), null);
        assertEquals(403, refused.status());
        assertEquals("origin-not-allowed", code(refused));
        assertEquals("Origin https://evil.example is not in [editor] allowedOrigins.", message(refused));
        assertEquals("https://evil.example", refused.headers().get("Access-Control-Allow-Origin"));
        assertEquals(List.of("Editor refused origin https://evil.example: it is not in [editor] allowedOrigins"), host.warnings);
        assertEquals(List.of("Cooper's editor could not pair: origin https://evil.example is not in allowedOrigins"), host.notices);

        direct("GET", "/v1/hello", null, Map.of("Origin", "https://other.example"), null);
        assertEquals(1, host.warnings.size(), "one line a minute for every origin together");
        assertEquals(1, host.notices.size());
        assertTrue(context.tokens().pairing(link.tokenId()).isPresent());
    }

    @Test
    void anAllowedOriginGetsCorsAndAProgramWithoutOneNone() {
        EditorResponse hello = direct("GET", "/v1/hello", null, Map.of("Origin", "HTTPS://Atlas.example"), null);
        assertEquals("HTTPS://Atlas.example", hello.headers().get("Access-Control-Allow-Origin"));
        assertEquals("Authorization, Content-Type, X-Atlas-Counter, X-Atlas-Challenge, If-None-Match", hello.headers().get("Access-Control-Allow-Headers"));
        assertEquals("ETag, Retry-After, X-Atlas-Server-Key, X-Atlas-Proof", hello.headers().get("Access-Control-Expose-Headers"));
        assertEquals(Map.of(), gate.handle(request(Transport.DIRECT, "GET", "/v1/hello", Map.of(), null)).toCompletableFuture().join().headers());
        assertEquals(204, direct("OPTIONS", "/v1/maps", null, Map.of("Origin", "https://evil.example"), null).status());
    }

    @Test
    void aRouteNeedsATokenWithItsScope() {
        String reader = pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.READ), List.of()));
        assertEquals("maps", body(get("/v1/maps?page=2", reader)).get("did").getAsString());
        assertEquals("unauthorized", code(get("/v1/maps", null)));
        assertEquals("unauthorized", code(get("/v1/maps", "atl_tok_Ab3dEf6hIj9kLm2n." + CHALLENGE)));
        EditorResponse missing = draw(reader, "1");
        assertEquals(403, missing.status());
        assertEquals("{\"code\":\"scope-missing\",\"message\":\"This token lacks draw.\",\"scope\":\"draw\"}", body(missing).get("error").toString());
        assertEquals("No endpoint GET /v1/nothing.", message(get("/v1/nothing", reader)));
    }

    @Test
    void admissionChecksTheHeadBeforeTheBody() {
        String reader = pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.READ), List.of()));
        Map<String, String> bearer = Map.of("Authorization", "Bearer " + reader);
        assertTrue(gate.admit(request(Transport.RELAY, "GET", "/v1/maps", bearer, null)).authenticated());
        assertFalse(gate.admit(request(Transport.RELAY, "POST", "/v1/pair", Map.of(), null)).authenticated());
        assertEquals("scope-missing", code(gate.admit(request(Transport.RELAY, "POST", "/v1/maps", bearer, null)).refusal().orElseThrow()));
        assertEquals("unauthorized", code(gate.admit(request(Transport.RELAY, "POST", "/v1/maps", Map.of(), null)).refusal().orElseThrow()));
        assertEquals("origin-not-allowed", code(gate.admit(request(Transport.DIRECT, "POST", "/v1/pair", Map.of("Origin", "https://evil.example"), null)).refusal().orElseThrow()));
    }

    @Test
    void aCountedRequestRunsOnceForEachCounter() {
        String token = pair();
        assertEquals("X-Atlas-Counter is required on this request.", message(draw(token, null)));
        assertEquals("X-Atlas-Counter must be an integer.", message(draw(token, "one")));
        assertEquals(200, draw(token, "5").status());
        EditorResponse replayed = draw(token, "5");
        assertEquals(409, replayed.status());
        assertEquals("counter-replayed", code(replayed));
        assertEquals(5, body(replayed).getAsJsonObject("error").get("counter").getAsLong());
    }

    @Test
    void requestsPastTheRateAreRefusedAndSummedUpOnce() throws IOException {
        open(ServiceFixtures.limits(1, 8, 10, 64));
        String token = pair();
        assertEquals(200, get("/v1/maps", token).status());
        assertEquals(200, get("/v1/maps", token).status());
        EditorResponse limited = get("/v1/maps", token);
        assertEquals(429, limited.status());
        assertEquals("1", limited.headers().get("Retry-After"));
        clock.advance(Duration.ofSeconds(5));
        gate.housekeeping();
        gate.housekeeping();
        String id = context.tokens().list().getFirst().id();
        assertEquals(List.of("Editor " + id + ": 1 request refused by the rate limit in the last 5 s ([editor] requestsPerSecond = 1, concurrentRequestsPerToken = 8)"), host.warnings);
    }

    @Test
    void requestsPastTheNumberAtOnceAreRefusedUntilOneEnds() throws IOException {
        open(ServiceFixtures.limits(20, 1, 10, 64));
        String token = pair();
        EditorRequest slow = request(Transport.RELAY, "GET", "/v1/slow", Map.of("Authorization", "Bearer " + token), null);
        gate.handle(slow);
        assertEquals("At most 1 requests run at once per token.", message(get("/v1/maps", token)));
        module.slow.getFirst().complete(Module.ok("slow"));
        assertEquals(200, get("/v1/maps", token).status());
    }

    @Test
    void aFullLaneIsBusyAndAFailureKeepsItsReasonInTheLog() {
        String token = pair();
        host.logs.clear();
        full = true;
        assertEquals("busy", code(get("/v1/maps", token)));
        full = false;
        EditorResponse broken = get("/v1/broken", token);
        assertEquals(500, broken.status());
        assertEquals("The server could not complete the request; see the server log.", message(broken));
        assertEquals(List.of("Editor request failed: IOException: disk gone"), host.warnings);
    }

    @Test
    void anErrorAnswersAndGivesItsPlaceBack() throws IOException {
        open(ServiceFixtures.limits(20, 1, 10, 64));
        String token = pair();
        for (int attempt = 0; attempt < 3; attempt++) assertEquals("internal", code(get("/v1/fatal", token)));
        assertEquals("internal", code(get("/v1/fatal/files", token)));
        assertEquals(200, get("/v1/maps", token).status());
        module.whileOpening = () -> { throw new NoClassDefFoundError("Maps"); };
        assertEquals(500, stream(token, new Sink()).response().status());
        assertEquals(0, context.streams().open());
        assertTrue(context.files("Maps could not be swept", () -> { throw new OutOfMemoryError("heap"); }));
        assertEquals("Maps could not be swept: heap", host.warnings.getLast());
    }

    @Test
    void workQueuedForARevokedTokenDoesNotRun() throws IOException {
        String token = pair();
        hold = true;
        CompletableFuture<EditorResponse> answer = gate.handle(request(Transport.RELAY, "GET", "/v1/maps", Map.of("Authorization", "Bearer " + token), null)).toCompletableFuture();
        gate.revoke("all", "by command");
        waiting.remove().run();
        assertEquals("token-revoked", code(answer.join()));
    }

    @Test
    void queuedWorkGetsTheScopesTheTokenHasWhenItStarts() throws Exception {
        pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.READ, Scope.DRAW_COMMANDS), List.of()));
        EditorTokens.Token<Scope> asked = context.tokens().list().getFirst();
        List<Set<Scope>> scopes = new ArrayList<>();
        hold = true;
        context.files(asked, (EditorTokens.Token<Scope> now) -> {
            scopes.add(Set.copyOf(now.scopes()));
            return EditorResponse.json(200, new JsonObject());
        });
        context.tokens().dropScope(asked.id(), Scope.DRAW_COMMANDS);
        waiting.remove().run();
        assertEquals(List.of(Set.of(Scope.READ)), scopes);
    }

    @Test
    void tokenDescribesThePairing() {
        String token = pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.READ), List.of("shop")));
        JsonObject described = body(get("/v1/token", token));
        assertEquals("laptop", described.get("label").getAsString());
        assertEquals("[\"shop\"]", described.get("folders").toString());
        assertEquals("Twin Peaks", described.get("serverName").getAsString());
        assertEquals(context.identity().fingerprint(), described.get("fingerprint").getAsString());
        String bare = pair(new EditorTokens.Grant<>("", Optional.empty(), List.of(Scope.READ), List.of(), Duration.ofDays(1)));
        assertFalse(body(get("/v1/token", bare)).has("label"));
    }

    @Test
    void aBrowserEndsItsOwnPairingAndMayRepeatIt() {
        String token = pair();
        String id = context.tokens().list().getFirst().id();
        Sink sink = new Sink();
        stream(token, sink);
        assertEquals(204, direct("DELETE", "/v1/token", token, Map.of(), null).status());
        assertTrue(sink.closed);
        assertEquals("token-revoked", sink.frames.getLast().get("reason").getAsString());
        assertEquals("Editor token " + id + " (laptop) was revoked by its browser", host.notices.getLast());
        assertEquals(List.of("ended " + id), module.seen);
        assertEquals(204, direct("DELETE", "/v1/token", token, Map.of(), null).status());
        assertTrue(gate.admit(request(Transport.RELAY, "DELETE", "/v1/token", Map.of("Authorization", "Bearer " + token), null)).refusal().isEmpty());
        assertEquals("token-revoked", code(get("/v1/token", token)));
        assertEquals("unauthorized", code(direct("DELETE", "/v1/token", null, Map.of(), null)));
    }

    @Test
    void aStreamStartsWithTheProductsOpenFrameThenWhatChangedMeanwhile() {
        String token = pair();
        JsonObject event = JsonParser.parseString("{\"type\":\"maps\"}").getAsJsonObject();
        module.whileOpening = () -> context.streams().publish(event);
        Sink sink = new Sink();
        EditorEventStream opened = stream(token, sink);
        assertTrue(opened.open());
        assertEquals(ORIGIN, opened.response().headers().get("Access-Control-Allow-Origin"));
        assertEquals(List.of(), sink.frames);
        context.streams().tick();
        context.streams().tick();
        assertEquals(List.of("open", "maps"), sink.types());
        assertEquals("{\"type\":\"open\",\"tokenId\":\"" + context.tokens().list().getFirst().id() + "\",\"expiresAt\":\"2027-01-03T10:00:00Z\",\"scopes\":[\"read\",\"draw\"],\"maps\":2}", sink.frames.getFirst().toString());
        opened.onClose().run();
        assertEquals(0, context.streams().open());
    }

    @Test
    void aStreamIsRefusedWithoutReadPastTheMaximumOrAfterTooManyGuesses() throws IOException {
        open(ServiceFixtures.limits(20, 8, 3, 1));
        String blind = pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.DRAW), List.of()));
        assertEquals("scope-missing", code(stream(blind, new Sink()).response()));
        String token = pair();
        assertTrue(stream(token, new Sink()).open());
        assertEquals("busy", code(stream(token, new Sink()).response()));
        clock.advance(Duration.ofMinutes(1));
        for (int guess = 0; guess < 3; guess++) assertEquals("unauthorized", code(stream("guess", new Sink()).response()));
        assertEquals("rate-limited", code(stream(token, new Sink()).response()));
    }

    @Test
    void anExpiredTokenEndsItsStream() throws IOException {
        String token = pair();
        Sink sink = new Sink();
        stream(token, sink);
        clock.advance(Duration.ofDays(7));
        gate.housekeeping();
        assertEquals("{\"type\":\"closing\",\"reason\":\"token-expired\"}", sink.frames.getLast().toString());
        assertEquals("token-expired", code(get("/v1/maps", token)));
        assertEquals(1, module.seen.size());
    }

    @Test
    void aPlayerWhoLosesThePairPermissionLosesTheToken() {
        pair();
        String id = context.tokens().list().getFirst().id();
        gate.recheckAdmins();
        assertEquals(1, context.tokens().list().size());
        host.permissions.put(ServiceFixtures.PERMISSIONS.pair(), EditorHost.Admin.NOT_ADMIN);
        gate.recheckAdmins();
        assertEquals(List.of(), context.tokens().list());
        assertEquals("Editor token " + id + " (laptop) was revoked after losing atlas.editor.pair", host.notices.getLast());
    }

    @Test
    void losingTheCommandsPermissionDropsOnlyThatScope() {
        pair(ServiceFixtures.grant(Optional.of(COOPER), List.of(Scope.values()), List.of()));
        host.permissions.put(ServiceFixtures.PERMISSIONS.commands(), EditorHost.Admin.NOT_ADMIN);
        gate.recheckAdmins();
        assertEquals(List.of(Scope.READ, Scope.DRAW), context.tokens().list().getFirst().scopes());
    }

    @Test
    void anOpenLinkEndsWithItsMakersPermission() throws IOException {
        EditorTokens.Pairing<Scope> plain = context.tokens().pair(ServiceFixtures.grant());
        EditorTokens.Pairing<Scope> commands = context.tokens().pair(ServiceFixtures.grant(Optional.of(COOPER), List.of(Scope.values()), List.of()));
        EditorTokens.Pairing<Scope> console = context.tokens().pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.values()), List.of()));
        gate.recheckAdmins();
        assertEquals(3, context.tokens().pendingPairings());
        host.permissions.put(ServiceFixtures.PERMISSIONS.commands(), EditorHost.Admin.NOT_ADMIN);
        gate.recheckAdmins();
        assertEquals("pairing-revoked", code(exchange(commands)));
        assertEquals(List.of("Cooper's editor could not pair: the link was revoked after losing atlas.editor.commands"), host.notices);
        host.permissions.put(ServiceFixtures.PERMISSIONS.pair(), EditorHost.Admin.UNKNOWN);
        gate.recheckAdmins();
        assertEquals(2, context.tokens().pendingPairings());
        host.permissions.put(ServiceFixtures.PERMISSIONS.pair(), EditorHost.Admin.NOT_ADMIN);
        gate.recheckAdmins();
        assertEquals("pairing-revoked", code(exchange(plain)));
        assertEquals(200, exchange(console).status());
    }

    @Test
    void anUnconfirmedPlayerKeepsTheTokenForSevenDaysAndTheConsoleForever() {
        String token = pair();
        pair(ServiceFixtures.grant(Optional.empty(), List.of(Scope.READ), List.of()));
        host.permissions.put(ServiceFixtures.PERMISSIONS.pair(), EditorHost.Admin.UNKNOWN);
        clock.advance(Duration.ofDays(6));
        get("/v1/token", token);
        gate.recheckAdmins();
        assertEquals(2, context.tokens().list().size());
        clock.advance(Duration.ofDays(1));
        gate.recheckAdmins();
        assertEquals(List.of(Optional.empty()), context.tokens().list().stream().map((EditorTokens.Token<Scope> left) -> left.admin()).toList());
        assertTrue(host.notices.getLast().endsWith("was revoked after 7 days without confirming atlas.editor.pair"));
    }

    @Test
    void aRevokeTheDiskRefusesStillEndsTheStreamAndSaysSo() throws IOException {
        EditorFixtures.TestWrite disk = new EditorFixtures.TestWrite();
        Files.createDirectories(data.resolve("editor"));
        context = new EditorContext<>(ServiceFixtures.TOML, host, data, ServiceFixtures.SETTINGS, disk, clock, this::lane, (Duration delay, Runnable task) -> {});
        module = new Module(context);
        gate = new EditorGate<>(context, module);
        String token = pair();
        Sink sink = new Sink();
        stream(token, sink);
        disk.failing = true;
        IOException unsaved = assertThrows(IOException.class, () -> gate.revoke("all", "by command"));
        assertEquals("revoked until the server stops, but editor/tokens.json could not be written (disk full); Atlas tries again every second", unsaved.getMessage());
        assertTrue(sink.closed);
        assertEquals("token-revoked", code(get("/v1/maps", token)));
    }

    @Test
    void aModuleWithItsOwnReportsHearsEverythingInPlaceOfTheChat() throws IOException {
        module.reports = new ServiceFixtures.Reports();
        gate = new EditorGate<>(context, module);
        host.permissions.put(ServiceFixtures.PERMISSIONS.commands(), EditorHost.Admin.NOT_ADMIN);
        EditorTokens.Pairing<Scope> link = context.tokens().pair(ServiceFixtures.grant(Optional.of(COOPER), List.of(Scope.values()), List.of()));
        String first = body(exchange(link)).get("token").getAsString();
        exchange(link);
        gate.recheckAdmins();
        direct("DELETE", "/v1/token", first, Map.of(), null);
        pair();
        gate.revoke("all", "by command");
        EditorTokens.Pairing<Scope> open = context.tokens().pair(ServiceFixtures.grant());
        direct("GET", "/v1/hello", null, Map.of("Origin", "https://evil.example"), null);
        clock.advance(Duration.ofMinutes(10));
        exchange(open);
        assertEquals(List.of("paired laptop from 10.0.0.7", "unpaired " + link.tokenId() + " pairing-used from 10.0.0.7", "dropped laptop after losing atlas.editor.commands",
                "revoked laptop by its browser 10.0.0.7", "paired laptop from 10.0.0.7", "revoked laptop by command",
                "refused " + open.tokenId() + ": origin https://evil.example is not in allowedOrigins", "unpaired " + open.tokenId() + " pairing-expired from 10.0.0.7",
                "refused " + open.tokenId() + ": the link expired; make a new one"), module.reports.lines);
        assertEquals(List.of(), host.notices);
        assertEquals(List.of(), host.logs);
    }

    @Test
    void workNobodyWaitsForSaysTheSameFailureOnceInTenMinutes() {
        for (int attempt = 0; attempt < 3; attempt++) context.files("Maps could not be swept", () -> { throw new IOException("disk gone"); });
        assertEquals(List.of("Maps could not be swept: disk gone"), host.warnings);
        clock.advance(Duration.ofMinutes(10));
        context.files("Maps could not be swept", () -> { throw new IOException("disk gone"); });
        assertEquals(2, host.warnings.size());
    }
}
