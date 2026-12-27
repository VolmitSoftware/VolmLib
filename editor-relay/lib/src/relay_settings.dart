import 'package:editor_relay/src/relay_limits.dart';
import 'package:editor_relay/src/relay_origins.dart';

/// Process settings read from environment variables (see README).
final class RelaySettings {
  final int port;
  final String address;
  final List<String> allowedAppOrigins;

  /// Limits of Gloss, Animus and Iris, and those that hold for all four.
  final RelayLimits limits;
  final RelayLimits reactLimits;

  /// Proxies in front of the relay that append to `X-Forwarded-For`: 1 behind
  /// Cloud Run, 0 when browsers connect to the relay directly.
  final int trustedProxyHops;

  /// Where clients reach the relay. With it and [revision], a replaced relay
  /// sends its connections over to the new one.
  final Uri? publicUrl;

  /// The name Cloud Run gave the revision this process belongs to.
  final String? revision;

  const RelaySettings({
    required this.port,
    required this.address,
    required this.allowedAppOrigins,
    required this.limits,
    required this.reactLimits,
    required this.trustedProxyHops,
    required this.publicUrl,
    required this.revision,
  });

  /// Throws [FormatException] or [ArgumentError] naming the bad variable.
  factory RelaySettings.fromEnvironment(Map<String, String> environment) {
    final _Environment values = _Environment(environment);
    final String? origins = values.text('ALLOWED_APP_ORIGINS');
    return RelaySettings(
      port: values.integer('PORT', 8080, 1, 65535),
      address: values.text('BIND_ADDRESS') ?? '0.0.0.0',
      allowedAppOrigins: List<String>.unmodifiable(
        normalizeOrigins(origins?.split(',') ?? defaultAllowedAppOrigins),
      ),
      limits: values.limits(const RelayLimits()),
      reactLimits: values.limits(RelayLimits.react, own: 'REACT_'),
      trustedProxyHops: values.integer('TRUSTED_PROXY_HOPS', 1, 0, 8),
      publicUrl: values.address('PUBLIC_URL'),
      revision: values.text('K_REVISION'),
    );
  }
}

final class _Environment {
  final Map<String, String> _values;

  const _Environment(this._values);

  String? text(String name) {
    final String? value = _values[name]?.trim();
    return value == null || value.isEmpty ? null : value;
  }

  int integer(String name, int fallback, int minimum, int maximum) {
    final String? raw = text(name);
    if (raw == null) return fallback;
    final int? value = int.tryParse(raw);
    if (value == null || value < minimum || value > maximum) {
      throw FormatException(
        '$name must be an integer from $minimum through $maximum',
      );
    }
    return value;
  }

  Uri? address(String name) {
    final String? raw = text(name);
    if (raw == null) return null;
    final String? origin = normalizeOrigin(raw);
    if (origin == null) {
      throw FormatException('$name must be an https address without a path');
    }
    return Uri.parse(origin);
  }

  Duration seconds(String name, Duration fallback) =>
      Duration(seconds: integer(name, fallback.inSeconds, 1, 3600));

  /// [own] prefixes the rates and the counts of browsers, which the two
  /// protocols set apart; every other variable counts for both.
  RelayLimits limits(RelayLimits defaults, {String own = ''}) {
    final RelayLimits limits = RelayLimits(
      maxAppMessagesPerWindow: integer(
        '${own}MAX_APP_MESSAGES_PER_SECOND',
        defaults.maxAppMessagesPerWindow,
        1,
        10000,
      ),
      maxAgentMessagesPerWindow: integer(
        '${own}MAX_AGENT_MESSAGES_PER_SECOND',
        defaults.maxAgentMessagesPerWindow,
        1,
        100000,
      ),
      maxAppsPerServer: integer(
        '${own}MAX_APPS_PER_SERVER',
        defaults.maxAppsPerServer,
        1,
        4096,
      ),
      maxAppsPerAddressPerServer: integer(
        '${own}MAX_APPS_PER_ADDRESS_PER_SERVER',
        defaults.maxAppsPerAddressPerServer,
        1,
        4096,
      ),
      maxAppsSigningInPerServer: integer(
        '${own}MAX_APPS_SIGNING_IN_PER_SERVER',
        defaults.maxAppsSigningInPerServer,
        1,
        4096,
      ),
      maxAppsSigningInPerAddressPerServer: integer(
        '${own}MAX_APPS_SIGNING_IN_PER_ADDRESS_PER_SERVER',
        defaults.maxAppsSigningInPerAddressPerServer,
        1,
        4096,
      ),
      maxFrameBytes: integer(
        'MAX_FRAME_BYTES',
        defaults.maxFrameBytes,
        1024,
        16 * 1024 * 1024,
      ),
      maxQueuedBytes: integer(
        'MAX_QUEUED_BYTES',
        defaults.maxQueuedBytes,
        1024,
        1 << 30,
      ),
      maxQueuedBytesTotal: integer(
        'MAX_QUEUED_BYTES_TOTAL',
        defaults.maxQueuedBytesTotal,
        1024,
        1 << 40,
      ),
      maxPendingPerApp: integer(
        'MAX_PENDING_PER_APP',
        defaults.maxPendingPerApp,
        1,
        4096,
      ),
      maxStreamsPerApp: integer(
        'MAX_STREAMS_PER_APP',
        defaults.maxStreamsPerApp,
        1,
        64,
      ),
      maxPendingGlobal: integer(
        'MAX_PENDING_GLOBAL',
        defaults.maxPendingGlobal,
        1,
        100000,
      ),
      maxAgentConnectionsPerAddress: integer(
        'MAX_SERVER_CONNECTIONS_PER_ADDRESS',
        defaults.maxAgentConnectionsPerAddress,
        1,
        100000,
      ),
      maxAppConnectionsPerAddress: integer(
        '${own}MAX_APP_CONNECTIONS_PER_ADDRESS',
        defaults.maxAppConnectionsPerAddress,
        1,
        100000,
      ),
      maxAgents: integer('MAX_SERVERS', defaults.maxAgents, 1, 100000),
      maxApps: integer('MAX_APPS', defaults.maxApps, 1, 100000),
      maxAppOutboundQueue: defaults.maxAppOutboundQueue,
      maxAgentOutboundQueue: defaults.maxAgentOutboundQueue,
      handshakeTimeout: seconds(
        'HANDSHAKE_TIMEOUT_SECONDS',
        defaults.handshakeTimeout,
      ),
      subscriptionTimeout: seconds(
        'SUBSCRIPTION_TIMEOUT_SECONDS',
        defaults.subscriptionTimeout,
      ),
      signInTimeout: seconds('SIGN_IN_TIMEOUT_SECONDS', defaults.signInTimeout),
      requestTimeout: seconds(
        'REQUEST_TIMEOUT_SECONDS',
        defaults.requestTimeout,
      ),
      pingInterval: seconds('PING_INTERVAL_SECONDS', defaults.pingInterval),
    );
    limits.validate();
    return limits;
  }
}
