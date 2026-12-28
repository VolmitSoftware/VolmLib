package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.ListenerSettings;
import art.arcane.volmlib.util.editor.relay.RelaySettings;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A product's editor settings after its config file checked them. A change to a bind key restarts only the listener, a change
 * to a relay key only the relay client, and everything else applies to the next request. A product without a setting for one
 * of the limits passes a constant. {@code uploadRoute} and {@code uploadBodyBytes} are those of {@link ListenerSettings}.
 */
public record EditorServiceSettings(boolean enabled, String serverName, String editorUrl, boolean listenerEnabled, String listenAddress, int port, String advertisedUrl,
                                    List<String> trustedProxies, String tlsCertificate, String tlsPrivateKey, List<String> allowedOrigins, int tokenDays,
                                    int requestBodyBytes, int concurrentRequestsPerToken, int requestsPerSecond, int pairAttemptsPerMinute, int openConnections,
                                    int eventFramesPerSecond, boolean relayEnabled, String relayUrl, int relayReconnectMinSeconds, int relayReconnectMaxSeconds,
                                    int relayFrameBytes, int relayConcurrentRequests, String uploadRoute, int uploadBodyBytes) {
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "localhost", "::1", "0:0:0:0:0:0:0:1", "[::1]");

    public EditorServiceSettings {
        Objects.requireNonNull(serverName);
        Objects.requireNonNull(editorUrl);
        Objects.requireNonNull(listenAddress);
        Objects.requireNonNull(advertisedUrl);
        Objects.requireNonNull(tlsCertificate);
        Objects.requireNonNull(tlsPrivateKey);
        Objects.requireNonNull(relayUrl);
        Objects.requireNonNull(uploadRoute);
        if (concurrentRequestsPerToken < 1 || requestsPerSecond < 1 || eventFramesPerSecond < 1) throw new IllegalArgumentException("limits must be at least 1");
        trustedProxies = List.copyOf(trustedProxies);
        allowedOrigins = List.copyOf(allowedOrigins);
    }

    /** Settings without an upload route. */
    public EditorServiceSettings(boolean enabled, String serverName, String editorUrl, boolean listenerEnabled, String listenAddress, int port, String advertisedUrl,
                                 List<String> trustedProxies, String tlsCertificate, String tlsPrivateKey, List<String> allowedOrigins, int tokenDays,
                                 int requestBodyBytes, int concurrentRequestsPerToken, int requestsPerSecond, int pairAttemptsPerMinute, int openConnections,
                                 int eventFramesPerSecond, boolean relayEnabled, String relayUrl, int relayReconnectMinSeconds, int relayReconnectMaxSeconds,
                                 int relayFrameBytes, int relayConcurrentRequests) {
        this(enabled, serverName, editorUrl, listenerEnabled, listenAddress, port, advertisedUrl, trustedProxies, tlsCertificate, tlsPrivateKey, allowedOrigins, tokenDays,
                requestBodyBytes, concurrentRequestsPerToken, requestsPerSecond, pairAttemptsPerMinute, openConnections, eventFramesPerSecond, relayEnabled, relayUrl,
                relayReconnectMinSeconds, relayReconnectMaxSeconds, relayFrameBytes, relayConcurrentRequests, "", 0);
    }

    /** These settings with larger bodies at one route. */
    public EditorServiceSettings withUploads(String route, int bodyBytes) {
        return new EditorServiceSettings(enabled, serverName, editorUrl, listenerEnabled, listenAddress, port, advertisedUrl, trustedProxies, tlsCertificate, tlsPrivateKey, allowedOrigins,
                tokenDays, requestBodyBytes, concurrentRequestsPerToken, requestsPerSecond, pairAttemptsPerMinute, openConnections, eventFramesPerSecond, relayEnabled, relayUrl,
                relayReconnectMinSeconds, relayReconnectMaxSeconds, relayFrameBytes, relayConcurrentRequests, route, bodyBytes);
    }

    public static boolean loopback(String host) { return host != null && LOOPBACK.contains(host.toLowerCase(Locale.ROOT)); }

    public boolean tls() { return !tlsCertificate.isEmpty() && !tlsPrivateKey.isEmpty(); }

    /** True when {@code origin} is one of {@code allowedOrigins}; scheme and host compare without case. */
    public boolean allowsOrigin(String origin) { return origin(origin).filter(allowedOrigins::contains).isPresent(); }

    /** {@code scheme://host[:port]} with scheme and host in lower case and a default port left out; empty for others. */
    public static Optional<String> origin(String text) {
        URI uri;
        try { uri = new URI(text.strip()); }
        catch (URISyntaxException invalid) { return Optional.empty(); }
        if (uri.getScheme() == null || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawPath() != null && !uri.getRawPath().isEmpty()
                || uri.getRawQuery() != null || uri.getRawFragment() != null) return Optional.empty();
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        boolean usual = port == -1 || port == 443 && scheme.equals("https") || port == 80 && scheme.equals("http");
        return Optional.of(scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (usual ? "" : ":" + port));
    }

    ListenerSettings listener() {
        return new ListenerSettings(listenAddress, port, tlsCertificate, tlsPrivateKey, openConnections, trustedProxies, requestBodyBytes, uploadRoute, uploadBodyBytes);
    }

    RelaySettings relay() {
        return new RelaySettings(relayEnabled, relayUrl, relayReconnectMinSeconds, relayReconnectMaxSeconds, relayFrameBytes, relayConcurrentRequests);
    }

    /** True when {@code next} needs a new listener socket. */
    boolean rebind(EditorServiceSettings next) { return listenerEnabled != next.listenerEnabled || listener().rebind(next.listener()); }

    /** True when {@code next} needs a new relay client. */
    boolean relayChanged(EditorServiceSettings next) { return !relay().equals(next.relay()); }
}
