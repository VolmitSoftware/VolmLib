package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorProduct;
import art.arcane.volmlib.util.editor.EditorRefusal;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.PairingRate;
import art.arcane.volmlib.util.editor.transport.EditorEventSink;
import art.arcane.volmlib.util.editor.transport.EditorEventStream;
import art.arcane.volmlib.util.editor.transport.EditorRequest;
import art.arcane.volmlib.util.editor.transport.EditorRequestHandler;
import art.arcane.volmlib.util.editor.transport.EditorResponse;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A product's {@code /v1} API behind both transports. Every check that knows no product lives here: origins, bearer tokens,
 * scopes, counters, request rates and concurrency, with the routes {@code hello}, {@code pair}, {@code token} and
 * {@code events}. The product's {@link EditorModule} answers the rest.
 */
public final class EditorGate<S extends EditorScope> implements EditorRequestHandler {
    public static final int PROTOCOL = 1;
    /** How long a token keeps working while the server cannot tell whether its player still holds the pair permission. */
    public static final Duration UNCONFIRMED_ADMIN = Duration.ofDays(7);
    private static final String HELLO = "/v1/hello", PAIR = "/v1/pair", TOKEN = "/v1/token";
    private static final Pattern TOKEN_ID = Pattern.compile("tok_[A-Za-z0-9_-]{8,60}"), SECRET = Pattern.compile("[A-Za-z0-9_-]{43}"), RELEASE = Pattern.compile("\\d+\\.\\d+(\\.\\d+)?");

    private final EditorContext<S> context;
    private final EditorModule<S> module;
    private final EditorReports<S> reports;
    private final PairingRate rate;
    private final Map<String, String> cors;
    private final Map<String, AtomicInteger> inFlight = new ConcurrentHashMap<>();
    private final Map<String, double[]> buckets = new ConcurrentHashMap<>();

    public EditorGate(EditorContext<S> context, EditorModule<S> module) {
        this.context = Objects.requireNonNull(context);
        this.module = Objects.requireNonNull(module);
        reports = module.reports().orElse(context.notices());
        rate = new PairingRate(context.clock(), () -> context.settings().pairAttemptsPerMinute());
        EditorProduct product = context.spec().product();
        cors = Map.of("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS",
                "Access-Control-Allow-Headers", "Authorization, Content-Type, " + product.counterHeader() + ", " + product.header("Challenge") + ", If-None-Match",
                "Access-Control-Expose-Headers", "ETag, Retry-After, " + product.header("Server-Key") + ", " + product.header("Proof"),
                "Access-Control-Max-Age", "600", "Access-Control-Allow-Private-Network", "true", "Vary", "Origin");
    }

    @Override
    public CompletionStage<EditorResponse> handle(EditorRequest request) {
        CompletionStage<EditorResponse> answer;
        try { answer = answer(request); }
        catch (EditorError refused) { answer = done(EditorReplies.error(refused)); }
        catch (RuntimeException | Error failure) { answer = done(context.internal(failure)); }
        return answer.handle((EditorResponse response, Throwable failure) -> {
            EditorResponse result = response;
            if (failure != null) {
                Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
                result = cause instanceof EditorError refused ? EditorReplies.error(refused) : context.internal(cause);
            }
            return EditorReplies.withHeaders(result, cors(request, request.method().equals("OPTIONS") || result.status() >= 400));
        });
    }

    /** A head is checked before its body is read: the origin, and outside the open endpoints the token and scope. */
    @Override
    public Admission admit(EditorRequest head) {
        try {
            if (head.method().equals("OPTIONS")) return Admission.OPEN;
            origin(head);
            if (head.route().equals(HELLO) || head.route().equals(PAIR) || forgets(head)) return Admission.OPEN;
            EditorTokens.Token<S> token = authenticate(head);
            Optional<EditorRoute<S>> route = module.route(head.method(), segments(head));
            if (route.isPresent()) scope(route.get(), token);
            return Admission.AUTHENTICATED;
        } catch (EditorError refused) {
            return Admission.refused(EditorReplies.withHeaders(EditorReplies.error(refused), cors(head, true)));
        }
    }

    private CompletionStage<EditorResponse> answer(EditorRequest request) throws EditorError {
        String method = request.method(), path = request.route();
        if (method.equals("OPTIONS")) return done(EditorReplies.empty(204));
        origin(request);
        if (method.equals("GET") && path.equals(HELLO)) return done(hello(request));
        if (method.equals("POST") && path.equals(PAIR)) return done(pair(request));
        if (forgets(request)) return done(forget(request));
        EditorTokens.Token<S> token = authenticate(request);
        EditorRoute<S> route = method.equals("GET") && path.equals(TOKEN)
                ? new EditorRoute<>(Optional.empty(), false, (EditorRequest asked, EditorTokens.Token<S> own) -> done(token(own)))
                : module.route(method, segments(request)).orElseThrow(() -> new EditorError(EditorError.Code.NOT_FOUND, "No endpoint " + method + " " + path + "."));
        scope(route, token);
        bucket(token);
        if (route.counted()) counter(request, token);
        AtomicInteger running = inFlight.computeIfAbsent(token.id(), (String id) -> new AtomicInteger());
        int limit = context.settings().concurrentRequestsPerToken();
        if (running.incrementAndGet() > limit) {
            running.decrementAndGet();
            context.warnings().limited(token.id());
            throw new EditorError(EditorError.Code.RATE_LIMITED, "At most " + limit + " requests run at once per token.", 250, null);
        }
        CompletionStage<EditorResponse> result;
        try {
            result = route.handler().handle(request, token);
        } catch (Throwable refused) {
            running.decrementAndGet();
            throw refused;
        }
        return result.whenComplete((EditorResponse response, Throwable failure) -> running.decrementAndGet());
    }

    EditorReports<S> reports() { return reports; }

    private static String[] segments(EditorRequest request) { return request.route().substring("/v1/".length()).split("/", -1); }

    private static CompletionStage<EditorResponse> done(EditorResponse response) { return CompletableFuture.completedFuture(response); }

    /**
     * CORS headers on the direct path. An allowed origin gets them on every answer. Any other origin gets them only on a
     * preflight and a refusal, so the browser can show why it was refused; every other request from it is refused.
     */
    private Map<String, String> cors(EditorRequest request, boolean preflightOrRefusal) {
        Optional<String> origin = request.header("Origin");
        if (request.transport() != EditorRequest.Transport.DIRECT || origin.isEmpty() || !preflightOrRefusal && !context.settings().allowsOrigin(origin.get())) return Map.of();
        Map<String, String> headers = new LinkedHashMap<>(cors);
        headers.put("Access-Control-Allow-Origin", origin.get());
        return headers;
    }

    /**
     * The relay checks origins on its own browser handshake; the direct path checks every request. No Origin means no browser.
     * A refused origin is logged once an hour and told to whoever has a pairing link open, and in all at most one line a minute
     * and one notice a minute per link, since a client can send any number of origins.
     */
    private void origin(EditorRequest request) throws EditorError {
        Optional<String> origin = request.header("Origin");
        if (request.transport() != EditorRequest.Transport.DIRECT || origin.isEmpty() || context.settings().allowsOrigin(origin.get())) return;
        String shown = EditorNotices.printable(origin.get().length() > 128 ? origin.get().substring(0, 128) : origin.get());
        String setting = context.spec().names().key("allowedOrigins");
        context.warnings().once("origin " + shown, Duration.ofHours(1), "origins", EditorWarnings.MINUTE, "Editor refused origin " + shown + ": it is not in " + setting);
        for (EditorTokens.Open<S> open : context.tokens().openPairings())
            if (context.warnings().due("origin notice " + shown + " " + open.tokenId(), Duration.ofHours(1), "origin notices " + open.tokenId(), EditorWarnings.MINUTE))
                reports.refused(open, "origin " + shown + " is not in allowedOrigins");
        throw new EditorError(EditorError.Code.ORIGIN_NOT_ALLOWED, "Origin " + shown + " is not in " + setting + ".");
    }

    private EditorTokens.Token<S> authenticate(EditorRequest request) throws EditorError {
        String header = request.header("Authorization").orElse("");
        if (!header.regionMatches(true, 0, "Bearer ", 0, 7)) throw new EditorError(EditorError.Code.UNAUTHORIZED, "Authorization: Bearer <token> is required.");
        try { return context.tokens().authenticate(header.substring(7).strip()); }
        catch (EditorRefusal refused) { throw EditorError.of(refused); }
    }

    private void scope(EditorRoute<S> route, EditorTokens.Token<S> token) throws EditorError {
        if (route.scope().isPresent() && !token.has(route.scope().get())) throw EditorError.scopeMissing(route.scope().get());
    }

    private void counter(EditorRequest request, EditorTokens.Token<S> token) throws EditorError {
        String name = context.spec().product().counterHeader();
        String header = request.header(name).orElseThrow(() -> new EditorError(EditorError.Code.INVALID_REQUEST, name + " is required on this request."));
        long value;
        try { value = Long.parseLong(header.strip()); }
        catch (NumberFormatException invalid) { throw new EditorError(EditorError.Code.INVALID_REQUEST, name + " must be an integer."); }
        try { context.tokens().advance(token.id(), value); }
        catch (EditorRefusal refused) { throw EditorError.of(refused); }
        catch (IOException failure) { throw new EditorError(EditorError.Code.INTERNAL, "The token store could not be written."); }
    }

    /** Token bucket: requestsPerSecond, bursting to twice that. */
    private void bucket(EditorTokens.Token<S> token) throws EditorError {
        double perSecond = context.settings().requestsPerSecond(), capacity = perSecond * 2;
        double[] bucket = buckets.computeIfAbsent(token.id(), (String id) -> new double[]{capacity, System.nanoTime()});
        synchronized (bucket) {
            long now = System.nanoTime();
            bucket[0] = Math.min(capacity, bucket[0] + (now - bucket[1]) / 1e9 * perSecond);
            bucket[1] = now;
            if (bucket[0] < 1) {
                context.warnings().limited(token.id());
                throw new EditorError(EditorError.Code.RATE_LIMITED, "Too many requests for this token.", (long) Math.ceil((1 - bucket[0]) / perSecond * 1000), null);
            }
            bucket[0]--;
        }
    }

    /**
     * The server's identity. A challenged hello on the direct path carries the proof the relay client adds on its own, so the
     * browser checks the key before it sends a secret.
     */
    private EditorResponse hello(EditorRequest request) {
        EditorProduct product = context.spec().product();
        JsonObject body = new JsonObject();
        body.addProperty("protocol", PROTOCOL);
        JsonArray protocols = new JsonArray();
        protocols.add(PROTOCOL);
        body.add("protocols", protocols);
        body.addProperty("fingerprint", context.identity().fingerprint());
        String version = context.host().version();
        Matcher release = RELEASE.matcher(context.host().minecraftVersion());
        body.addProperty(product.id(), version.length() > 64 ? version.substring(0, 64) : version);
        body.addProperty("platform", context.host().platform());
        body.addProperty("minecraft", release.lookingAt() ? release.group() : "0.0");
        body.addProperty("serverName", context.serverName());
        EditorResponse hello = EditorResponse.json(200, body);
        if (request.transport() != EditorRequest.Transport.DIRECT) return hello;
        return request.header(product.header("Challenge")).filter((String challenge) -> SECRET.matcher(challenge).matches())
                .map((String challenge) -> EditorReplies.withHeaders(hello, Map.of(product.header("Server-Key"), context.identity().serverKey(),
                        product.header("Proof"), context.identity().sign(product.proofPrefix() + challenge)))).orElse(hello);
    }

    private EditorResponse pair(EditorRequest request) throws EditorError {
        String address = EditorReplies.address(context.spec().product(), request);
        try { rate.pairing(address); }
        catch (EditorRefusal refused) { throw EditorError.of(refused); }
        JsonObject body = EditorReplies.body(request);
        EditorReplies.fields(body, Set.of("tokenId", "secret", "client"));
        String tokenId = EditorReplies.string(body, "tokenId", TOKEN_ID), secret = EditorReplies.string(body, "secret", SECRET);
        Optional<String> client = Optional.empty();
        JsonElement named = body.get("client");
        if (named != null) {
            if (!named.isJsonPrimitive() || !named.getAsJsonPrimitive().isString() || named.getAsString().length() > 128)
                throw new EditorError(EditorError.Code.INVALID_REQUEST, "client: at most 128 characters of text.");
            client = Optional.of(EditorNotices.printable(named.getAsString().strip())).filter((String text) -> !text.isEmpty());
        }
        Optional<EditorTokens.Open<S>> waiting = context.tokens().pairing(tokenId);
        Map.Entry<String, EditorTokens.Token<S>> issued;
        try {
            issued = context.tokens().exchange(tokenId, secret, client);
        } catch (IOException failure) {
            throw new EditorError(EditorError.Code.INTERNAL, "The token store could not be written.");
        } catch (EditorRefusal refused) {
            unpaired(refused.code(), tokenId, address, waiting);
            throw EditorError.of(refused);
        }
        EditorTokens.Token<S> token = issued.getValue();
        reports.paired(token, address);
        JsonObject response = new JsonObject();
        response.addProperty("token", issued.getKey());
        response.addProperty("tokenId", token.id());
        grant(response, token);
        response.addProperty("fingerprint", context.identity().fingerprint());
        response.addProperty("counter", token.counter());
        token.admin().ifPresent((UUID admin) -> response.addProperty("admin", admin.toString()));
        response.addProperty("serverName", context.serverName());
        return EditorResponse.json(200, response);
    }

    /** Tells the console, and for an expired link the player who made it, why a browser could not pair. */
    private void unpaired(EditorRefusal.Code code, String tokenId, String address, Optional<EditorTokens.Open<S>> waiting) {
        reports.unpaired(tokenId, code, address);
        if (code == EditorRefusal.Code.PAIRING_EXPIRED) {
            context.warnings().once("pair " + tokenId, Duration.ofHours(1), "Editor pairing " + tokenId + " failed: the link expired before it was opened; run "
                    + context.spec().product().pairCommand() + " again");
            waiting.ifPresent((EditorTokens.Open<S> open) -> reports.refused(open, "the link expired; make a new one"));
            return;
        }
        String why = switch (code) {
            case PAIRING_USED -> "the link was already used";
            case PAIRING_REVOKED -> "the link was revoked";
            default -> "the link is unknown";
        };
        context.warnings().once("pair unknown " + address, EditorWarnings.MINUTE, "Editor pairing from " + address + " failed: " + why);
    }

    private EditorResponse token(EditorTokens.Token<S> token) {
        JsonObject body = new JsonObject();
        body.addProperty("tokenId", token.id());
        if (!token.label().isBlank()) body.addProperty("label", token.label());
        grant(body, token);
        body.addProperty("serverName", context.serverName());
        body.addProperty("fingerprint", context.identity().fingerprint());
        return EditorResponse.json(200, body);
    }

    private static void grant(JsonObject body, EditorTokens.Token<? extends EditorScope> token) {
        body.add("scopes", EditorScopes.json(token.scopes()));
        if (!token.folders().isEmpty()) body.add("folders", EditorReplies.strings(token.folders()));
        body.addProperty("expiresAt", token.expires().toString());
        body.addProperty("lifetimeSeconds", token.lifetime().toSeconds());
    }

    private static boolean forgets(EditorRequest request) { return request.method().equals("DELETE") && request.route().equals(TOKEN); }

    /** {@code DELETE /v1/token}: the browser ends its own pairing. A repeat gets the same answer. */
    private EditorResponse forget(EditorRequest request) throws EditorError {
        EditorTokens.Token<S> token;
        try {
            token = authenticate(request);
        } catch (EditorError refused) {
            if (refused.code().equals(EditorError.Code.TOKEN_REVOKED)) return EditorReplies.empty(204);
            throw refused;
        }
        try { revoke(token.id(), "by its browser", Optional.of(EditorReplies.address(context.spec().product(), request))); }
        catch (IOException unsaved) { context.host().warn("Editor token " + token.id() + " was " + unsaved.getMessage()); }
        return EditorReplies.empty(204);
    }

    /**
     * {@code GET /v1/events}. The token comes in the Authorization header: the relay forwards the browser's, and the direct
     * listener copies it from the browser's first {@code auth} frame.
     */
    @Override
    public CompletionStage<EditorEventStream> openEvents(EditorRequest request, EditorEventSink sink) {
        String address = EditorReplies.address(context.spec().product(), request);
        try {
            origin(request);
            try { rate.guard(address); }
            catch (EditorRefusal refused) { throw EditorError.of(refused); }
            EditorTokens.Token<S> token;
            try {
                token = authenticate(request);
            } catch (EditorError refused) {
                rate.failed(address);
                throw refused;
            }
            S read = context.spec().scopes().read();
            if (!token.has(read)) throw EditorError.scopeMissing(read);
            if (context.streams().open() >= context.settings().openConnections()) throw new EditorError(EditorError.Code.BUSY, "The server has its maximum of event streams open.", 5000, null);
            EditorStreams.Opening opening = context.streams().open(token.id(), sink);
            try {
                // A revoke that ran before the stream was registered did not close it.
                context.tokens().stillValid(token.id());
                JsonObject first = new JsonObject();
                first.addProperty("type", "open");
                first.addProperty("tokenId", token.id());
                first.addProperty("expiresAt", token.expires().toString());
                first.add("scopes", EditorScopes.json(token.scopes()));
                opening.ready(first, module.stream(request, token, first));
            } catch (EditorRefusal refused) {
                opening.remove();
                throw EditorError.of(refused);
            } catch (Throwable refused) {
                opening.remove();
                throw refused;
            }
            AtomicBoolean closed = new AtomicBoolean();
            return CompletableFuture.completedFuture(new EditorEventStream(EditorReplies.withHeaders(EditorReplies.empty(200), cors(request, false)),
                    () -> { if (closed.compareAndSet(false, true)) opening.remove(); }));
        } catch (EditorError refused) {
            context.warnings().once("stream " + address + " " + refused.code().wireName(), EditorWarnings.MINUTE,
                    "Editor refused an event stream from " + address + ": " + refused.code().wireName());
            return CompletableFuture.completedFuture(EditorEventStream.refused(EditorReplies.error(refused)));
        } catch (RuntimeException | Error failure) {
            return CompletableFuture.completedFuture(EditorEventStream.refused(context.internal(failure)));
        }
    }

    /**
     * Revokes tokens and links, closes their streams and tells the players who made them. A revoke the store could not write
     * still ends the streams, then throws to say it is lost if the server stops before a later write.
     */
    public List<String> revoke(String idOrAll, String cause) throws IOException { return revoke(idOrAll, cause, Optional.empty()); }

    private List<String> revoke(String idOrAll, String cause, Optional<String> address) throws IOException {
        Map<String, EditorTokens.Token<S>> known = new HashMap<>();
        for (EditorTokens.Token<S> token : context.tokens().list()) known.put(token.id(), token);
        List<String> ids;
        EditorTokens.Unsaved unsaved = null;
        try {
            ids = context.tokens().revoke(idOrAll);
        } catch (EditorTokens.Unsaved failure) {
            ids = failure.ids();
            unsaved = failure;
        }
        for (String id : ids) {
            ended(id, "token-revoked");
            if (known.containsKey(id)) reports.revoked(known.get(id), cause, address);
        }
        if (unsaved != null)
            throw new IOException("revoked until the server stops, but " + unsaved.getMessage() + "; " + context.spec().product().name() + " tries again every second", unsaved);
        return ids;
    }

    private void ended(String tokenId, String reason) {
        context.streams().close(tokenId, reason);
        inFlight.remove(tokenId);
        buckets.remove(tokenId);
        module.ended(tokenId);
    }

    /** Called once a second by the service. */
    void housekeeping() throws IOException {
        context.warnings().tick(context.spec().names().limits(context.settings()));
        for (String expired : context.tokens().expire()) ended(expired, "token-expired");
    }

    /**
     * Revokes tokens whose player lost the pair permission, or went unconfirmed for {@link #UNCONFIRMED_ADMIN}. A token with
     * the commands scope also needs the commands permission: losing it drops only that scope. A link nobody opened yet ends
     * with either.
     */
    void recheckAdmins() {
        for (EditorTokens.Token<S> token : context.tokens().list()) token.admin().ifPresent((UUID admin) -> recheck(token, admin));
        for (EditorTokens.Open<S> link : context.tokens().openPairings()) link.grant().admin().ifPresent((UUID admin) -> recheck(link, admin));
    }

    private void recheck(EditorTokens.Open<S> link, UUID admin) {
        EditorPermissions permissions = context.spec().permissions();
        boolean commands = link.grant().scopes().contains(context.spec().scopes().commands());
        for (String node : commands ? List.of(permissions.pair(), permissions.commands()) : List.of(permissions.pair()))
            context.host().permission(admin, node, (EditorHost.Admin held) -> {
                if (held == EditorHost.Admin.NOT_ADMIN) recheck(() -> { if (!revoke(link.tokenId(), lost(node, held)).isEmpty()) reports.refused(link, "the link was revoked " + lost(node, held)); });
            });
    }

    private void recheck(EditorTokens.Token<S> token, UUID admin) {
        EditorPermissions permissions = context.spec().permissions();
        context.host().permission(admin, permissions.pair(), (EditorHost.Admin status) -> {
            boolean stale = !token.adminChecked().plus(UNCONFIRMED_ADMIN).isAfter(context.clock().instant());
            if (status == EditorHost.Admin.UNKNOWN && !stale) return;
            if (status != EditorHost.Admin.ADMIN) {
                recheck(() -> revoke(token.id(), lost(permissions.pair(), status)));
                return;
            }
            S commands = context.spec().scopes().commands();
            if (!token.has(commands)) {
                recheck(() -> context.tokens().confirmAdmin(token.id()));
                return;
            }
            context.host().permission(admin, permissions.commands(), (EditorHost.Admin held) -> {
                if (held == EditorHost.Admin.UNKNOWN && !stale) return;
                recheck(() -> {
                    if (held != EditorHost.Admin.ADMIN && context.tokens().dropScope(token.id(), commands)) reports.commandsDropped(token, lost(permissions.commands(), held));
                    context.tokens().confirmAdmin(token.id());
                });
            });
        });
    }

    private String lost(String node, EditorHost.Admin held) {
        return (held == EditorHost.Admin.UNKNOWN ? "after " + UNCONFIRMED_ADMIN.toDays() + " days without confirming " : "after losing ") + context.host().grantedBy(node);
    }

    // A full lane drops the check; the next minute repeats it.
    private void recheck(EditorContext.Quiet work) { context.files("Editor permission check failed", work); }
}
