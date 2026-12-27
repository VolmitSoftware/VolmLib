/// Bounds of one protocol of the relay. The defaults are those of the editors
/// (Gloss, Animus, Iris); [react] holds React's. Server connections and queued
/// bytes are bounded for both together, by the editors' values.
final class RelayLimits {
  static const int defaultMaxFrameBytes = 1024 * 1024;

  /// React's page opens one connection per server of a network, all of them to
  /// the proxy's key, so far more browsers meet at one fingerprint.
  static const RelayLimits react = RelayLimits(
    maxAppMessagesPerWindow: 240,
    maxAgentMessagesPerWindow: 5000,
    maxAppConnectionsPerAddress: 256,
    maxAppsPerServer: 1024,
    maxAppsPerAddressPerServer: 256,
    maxAppsSigningInPerServer: 64,
    maxAppsSigningInPerAddressPerServer: 32,
    maxAppOutboundQueue: 128,
    maxAgentOutboundQueue: 4096,
  );

  /// Largest UTF-8 text frame accepted from or forwarded to either side.
  final int maxFrameBytes;

  /// Frames one browser connection may send per [messageRateWindow].
  final int maxAppMessagesPerWindow;

  /// Frames one server connection may send per [messageRateWindow]. For the
  /// editors, answers to waiting requests do not count.
  final int maxAgentMessagesPerWindow;
  final Duration messageRateWindow;

  /// Requests one browser connection may have waiting for an answer.
  final int maxPendingPerApp;

  /// Open event streams per browser connection.
  final int maxStreamsPerApp;

  /// Requests waiting for an answer across the protocol.
  final int maxPendingGlobal;

  /// Browser connections subscribed to one server.
  final int maxAppsPerServer;

  /// Browser connections from one address subscribed to one server, so one
  /// address cannot take every [maxAppsPerServer] slot of a server.
  final int maxAppsPerAddressPerServer;

  /// Browser connections subscribed to one server that have not signed in
  /// yet. The rest of [maxAppsPerServer] is kept for signed-in browsers.
  final int maxAppsSigningInPerServer;

  /// Browser connections from one address subscribed to one server that have
  /// not signed in yet.
  final int maxAppsSigningInPerAddressPerServer;

  /// Open server connections from one address, registered or not.
  final int maxAgentConnectionsPerAddress;

  /// Open browser connections from one address, subscribed or not.
  final int maxAppConnectionsPerAddress;
  final int maxAgents;
  final int maxApps;

  /// Frames queued for sending on one browser connection before it is closed.
  final int maxAppOutboundQueue;

  /// Frames queued for sending on one server connection before it is closed.
  final int maxAgentOutboundQueue;

  /// Bytes queued for sending on one connection. A browser over it is closed;
  /// a server over it gets no more requests until its queue shrinks.
  final int maxQueuedBytes;

  /// Bytes queued for sending on all connections together. Past it the
  /// connection with the most of them is closed.
  final int maxQueuedBytesTotal;
  final Duration handshakeTimeout;
  final Duration subscriptionTimeout;

  /// Time a subscribed browser has to prove that its server accepts it before
  /// the relay closes it.
  final Duration signInTimeout;
  final Duration requestTimeout;
  final Duration pingInterval;

  const RelayLimits({
    this.maxFrameBytes = defaultMaxFrameBytes,
    this.maxAppMessagesPerWindow = 120,
    this.maxAgentMessagesPerWindow = 2000,
    this.messageRateWindow = const Duration(seconds: 1),
    this.maxPendingPerApp = 64,
    this.maxStreamsPerApp = 4,
    this.maxPendingGlobal = 4096,
    this.maxAppsPerServer = 64,
    this.maxAppsPerAddressPerServer = 8,
    this.maxAppsSigningInPerServer = 16,
    this.maxAppsSigningInPerAddressPerServer = 2,
    this.maxAgentConnectionsPerAddress = 128,
    this.maxAppConnectionsPerAddress = 64,
    this.maxAgents = 1000,
    this.maxApps = 4096,
    this.maxAppOutboundQueue = 256,
    this.maxAgentOutboundQueue = 1024,
    this.maxQueuedBytes = 16 * 1024 * 1024,
    this.maxQueuedBytesTotal = 128 * 1024 * 1024,
    this.handshakeTimeout = const Duration(seconds: 10),
    this.subscriptionTimeout = const Duration(seconds: 10),
    this.signInTimeout = const Duration(seconds: 30),
    this.requestTimeout = const Duration(seconds: 10),
    this.pingInterval = const Duration(seconds: 30),
  });

  /// True when one more browser of [group] (see `addressKey`) may subscribe to
  /// the server that already has [subscribers].
  bool admits(Iterable<Subscriber> subscribers, String? group) {
    int all = 0;
    int fromGroup = 0;
    int signingIn = 0;
    int signingInFromGroup = 0;
    for (final Subscriber other in subscribers) {
      final bool sameGroup = group != null && other.group == group;
      all++;
      if (sameGroup) fromGroup++;
      if (other.signedIn) continue;
      signingIn++;
      if (sameGroup) signingInFromGroup++;
    }
    return all < maxAppsPerServer &&
        fromGroup < maxAppsPerAddressPerServer &&
        signingIn < maxAppsSigningInPerServer &&
        signingInFromGroup < maxAppsSigningInPerAddressPerServer;
  }

  /// Throws [ArgumentError] naming the first bound outside its range.
  void validate() {
    _range(maxFrameBytes, 1024, 16 * 1024 * 1024, 'maxFrameBytes');
    _range(maxAppMessagesPerWindow, 1, 10000, 'maxAppMessagesPerWindow');
    _range(maxAgentMessagesPerWindow, 1, 100000, 'maxAgentMessagesPerWindow');
    if (messageRateWindow <= Duration.zero ||
        messageRateWindow > const Duration(minutes: 1)) {
      throw ArgumentError.value(messageRateWindow, 'messageRateWindow');
    }
    _range(maxPendingPerApp, 1, 4096, 'maxPendingPerApp');
    _range(maxStreamsPerApp, 1, 64, 'maxStreamsPerApp');
    _range(maxPendingGlobal, maxPendingPerApp, 100000, 'maxPendingGlobal');
    _range(maxAppsPerServer, 1, 4096, 'maxAppsPerServer');
    _range(maxAppsPerAddressPerServer, 1, 4096, 'maxAppsPerAddressPerServer');
    _range(maxAppsSigningInPerServer, 1, 4096, 'maxAppsSigningInPerServer');
    _range(
      maxAppsSigningInPerAddressPerServer,
      1,
      4096,
      'maxAppsSigningInPerAddressPerServer',
    );
    _range(
      maxAgentConnectionsPerAddress,
      1,
      100000,
      'maxAgentConnectionsPerAddress',
    );
    _range(
      maxAppConnectionsPerAddress,
      1,
      100000,
      'maxAppConnectionsPerAddress',
    );
    _range(maxAgents, 1, 100000, 'maxAgents');
    _range(maxApps, 1, 100000, 'maxApps');
    _range(maxAppOutboundQueue, 1, 65536, 'maxAppOutboundQueue');
    _range(maxAgentOutboundQueue, 1, 65536, 'maxAgentOutboundQueue');
    _range(maxQueuedBytes, maxFrameBytes, 1 << 30, 'maxQueuedBytes');
    // A server may queue twice the bound of one connection.
    _range(
      maxQueuedBytesTotal,
      maxQueuedBytes * 2,
      1 << 40,
      'maxQueuedBytesTotal',
    );
    _duration(handshakeTimeout, 'handshakeTimeout');
    _duration(subscriptionTimeout, 'subscriptionTimeout');
    _duration(signInTimeout, 'signInTimeout');
    _duration(requestTimeout, 'requestTimeout');
    _duration(pingInterval, 'pingInterval');
  }

  static void _range(int value, int minimum, int maximum, String name) {
    if (value < minimum || value > maximum) {
      throw ArgumentError.value(
        value,
        name,
        'must be from $minimum through $maximum',
      );
    }
  }

  static void _duration(Duration value, String name) {
    if (value <= Duration.zero || value > const Duration(hours: 1)) {
      throw ArgumentError.value(value, name);
    }
  }
}

/// A browser of one server as [RelayLimits.admits] counts it.
abstract interface class Subscriber {
  /// The browser's address as the per-address limits count it.
  String? get group;
  bool get signedIn;
}
