import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:crypto/crypto.dart';
import 'package:editor_relay/src/channel_queue.dart';
import 'package:editor_relay/src/frame_guard.dart';
import 'package:editor_relay/src/queue_budget.dart';
import 'package:editor_relay/src/react/react_broker.dart';
import 'package:editor_relay/src/react/react_identity.dart';
import 'package:editor_relay/src/react/react_sessions.dart';
import 'package:editor_relay/src/react/react_sink.dart';
import 'package:editor_relay/src/relay_address.dart';
import 'package:editor_relay/src/relay_broker.dart';
import 'package:editor_relay/src/relay_frame.dart';
import 'package:editor_relay/src/relay_limits.dart';
import 'package:editor_relay/src/relay_log.dart';
import 'package:editor_relay/src/relay_origins.dart';
import 'package:editor_relay/src/relay_request.dart';
import 'package:editor_relay/src/relay_sessions.dart';
import 'package:editor_relay/src/relay_sink.dart';
import 'package:editor_relay/src/revision_watch.dart';
import 'package:editor_relay/src/server_identity.dart';
import 'package:editor_relay/src/socket_session.dart';

/// Close code React's servers and pages answer with quick retries. Theirs
/// alone: the editors get 1001.
const int reactRestartCloseCode = 4012;

/// The relay without its listener: servers of Gloss, Animus and Iris on
/// `/agent` and their pages on `/app`, React's on `/react/agent` and
/// `/react/app`, `GET /healthz` with connection counts and `GET /revision`.
final class RelayService {
  final RelayLimits limits;
  final RelayLimits reactLimits;
  final RelayLog log;
  final int trustedProxyHops;

  /// The name of the deployed revision this process belongs to.
  final String? revision;
  final Set<String> _origins;
  final RelayBroker _broker;
  final ReactBroker _react;
  final ChallengeVerifier _verifier = ChallengeVerifier();
  final ReactVerifier _reactVerifier = ReactVerifier();
  final ConnectionCounts _serverConnections;
  final QueueBudget _budget;
  final Set<_Connection> _open = <_Connection>{};
  late final _Protocol _editors = _Protocol(
    limits: limits,
    maximumMessage: limits.maxFrameBytes,
    server: _editorServer,
    page: _editorPage,
  );

  // React answers a frame over the limit with an error frame, so its guard
  // lets one through that is not absurdly large.
  late final _Protocol _reacts = _Protocol(
    limits: reactLimits,
    maximumMessage: reactLimits.maxFrameBytes * 2,
    server: _reactServer,
    page: _reactPage,
  );
  RevisionWatch? _watch;
  bool _stopping = false;

  RelayService({
    required this.log,
    this.limits = const RelayLimits(),
    this.reactLimits = RelayLimits.react,
    this.trustedProxyHops = 1,
    this.revision,
    Iterable<String> allowedAppOrigins = defaultAllowedAppOrigins,
  }) : _origins = normalizeOrigins(allowedAppOrigins),
       _broker = RelayBroker(limits: limits),
       _react = ReactBroker(limits: reactLimits),
       _serverConnections = ConnectionCounts(
         maximum: limits.maxAgents * 2,
         maximumPerAddress: limits.maxAgentConnectionsPerAddress,
       ),
       _budget = QueueBudget(limits.maxQueuedBytesTotal);

  /// True while new connections belong elsewhere.
  bool get _leaving => _stopping || (_watch?.replaced ?? false);

  /// Answers [request], or returns null when it became a WebSocket.
  Future<RelayReply?> handle(RelayRequest request) async {
    try {
      return switch (request.path) {
        '/agent' => await _server(request, _editors),
        '/app' => await _browser(request, _editors),
        '/react/agent' => await _server(request, _reacts),
        '/react/app' => await _browser(request, _reacts),
        '/healthz' when request.method == 'GET' => RelayReply.json(
          HttpStatus.ok,
          _health(),
        ),
        '/revision' when request.method == 'GET' && revision != null =>
          RelayReply.text(HttpStatus.ok, revision!),
        _ => RelayReply.refused(HttpStatus.notFound, 'not found'),
      };
    } on Object catch (error) {
      log.failed(error);
      return RelayReply.refused(HttpStatus.internalServerError, 'failed');
    }
  }

  /// Writes the connection counts to the log when they changed.
  void report() => log.report(<String, int>{
    'servers': _broker.onlineCount,
    'pages': _broker.appCount,
    'react-servers': _react.onlineCount,
    'react-pages': _react.appCount,
  });

  /// Asks [ask] while connections are open, and sends them over to another
  /// revision that has taken the place of this one. Needs a [revision].
  void watchRevision(AskRevision ask) {
    _watch = RevisionWatch(
      own: revision!,
      ask: ask,
      connected: () => _open.isNotEmpty,
      onReplaced: handOver,
      onReturned: log.returned,
    )..start();
  }

  /// Closes every connection as [close] does, one after the other within
  /// [over], so that not all come back in the same moment.
  void handOver({Duration over = const Duration(seconds: 5)}) {
    final List<_Connection> connections = _open.toList();
    log.replaced(connections.length);
    for (final (int index, _Connection connection) in connections.indexed) {
      Timer(over * (index / connections.length), connection.sendAway);
    }
  }

  /// Tells every server and page that the relay stops, so that each connects
  /// again at once, and waits at most [grace] for them to answer.
  Future<void> close({Duration grace = const Duration(seconds: 2)}) async {
    _stopping = true;
    _watch?.stop();
    await Future.wait(<Future<void>>[
      for (final _Connection connection in _open.toList())
        connection.sendAway(),
    ]).timeout(grace, onTimeout: () => <void>[]);
  }

  Map<String, Object?> _health() => <String, Object?>{
    'status': 'ok',
    'protocol': relayProtocol,
    'servers': _broker.onlineCount,
    'apps': _broker.appCount,
    'pending': _broker.pendingCount,
    'streams': _broker.streamCount,
    'react': <String, Object?>{
      'servers': _react.onlineCount,
      'apps': _react.appCount,
      'pending': _react.pendingCount,
    },
  };

  /// Servers are no browsers, so one that sends an `Origin` is refused.
  Future<RelayReply?> _server(RelayRequest request, _Protocol protocol) async {
    if (request.headers['origin'] != null) {
      log.refused('origin');
      return RelayReply.refused(HttpStatus.forbidden, 'servers send no Origin');
    }
    final RelayLimits limits = protocol.limits;
    return _upgrade(request, protocol, _serverConnections, (
      FrameSocket socket,
      String address,
    ) {
      final ChannelQueue queue = ChannelQueue(
        socket,
        budget: _budget,
        maximumFrames: limits.maxAgentOutboundQueue,
        // The brokers stop handing it requests at half of this.
        maximumBytes: limits.maxQueuedBytes * 2,
      );
      return protocol.server(queue, address, null);
    });
  }

  Future<RelayReply?> _browser(RelayRequest request, _Protocol protocol) async {
    final String? origin = request.headers['origin']?.toLowerCase();
    if (origin == null || !_origins.contains(origin)) {
      log.refused('origin');
      return RelayReply.refused(HttpStatus.forbidden, 'origin not allowed');
    }
    final RelayLimits limits = protocol.limits;
    return _upgrade(request, protocol, protocol.pages, (
      FrameSocket socket,
      String address,
    ) {
      final ChannelQueue queue = ChannelQueue(
        socket,
        budget: _budget,
        maximumFrames: limits.maxAppOutboundQueue,
        maximumBytes: limits.maxQueuedBytes,
      );
      return protocol.page(queue, address, origin);
    });
  }

  _Connection _editorServer(ChannelQueue queue, String address, String? _) {
    late final AgentSession session;
    session = AgentSession(
      broker: _broker,
      verifier: _verifier,
      sink: _editorSink(queue, () => session),
    );
    return _Connection(queue, session, WebSocketStatus.goingAway);
  }

  _Connection _editorPage(ChannelQueue queue, String address, String? origin) {
    late final AppSession session;
    session = AppSession(
      broker: _broker,
      sink: _editorSink(queue, () => session),
      origin: origin,
      address: address,
    );
    return _Connection(queue, session, WebSocketStatus.goingAway);
  }

  _Connection _reactServer(ChannelQueue queue, String address, String? _) {
    late final ReactAgentSession session;
    session = ReactAgentSession(
      broker: _react,
      verifier: _reactVerifier,
      sink: _reactSink(queue, () => session),
    );
    return _Connection(queue, session, reactRestartCloseCode);
  }

  _Connection _reactPage(ChannelQueue queue, String address, String? _) {
    late final ReactAppSession session;
    session = ReactAppSession(
      broker: _react,
      sink: _reactSink(queue, () => session),
      address: address,
    );
    return _Connection(
      queue,
      session,
      reactRestartCloseCode,
      waitsForReader: true,
    );
  }

  ChannelSink _editorSink(
    ChannelQueue queue,
    SocketSession Function() session,
  ) => ChannelSink(
    queue,
    onRefused: (String code) {
      log.refused(code);
      session().onDone();
    },
  );

  ReactChannelSink _reactSink(
    ChannelQueue queue,
    SocketSession Function() session,
  ) => ReactChannelSink(
    queue,
    onRefused: () {
      log.refused('react');
      session().onDone();
    },
  );

  /// Makes [request] a WebSocket behind a [GuardedSocket], counted in
  /// [counts] until it ends.
  Future<RelayReply?> _upgrade(
    RelayRequest request,
    _Protocol protocol,
    ConnectionCounts counts,
    _Connection Function(FrameSocket socket, String address) open,
  ) async {
    final String? key = request.webSocketKey;
    if (key == null) {
      return RelayReply.refused(
        HttpStatus.badRequest,
        'WebSocket 13 connections only',
      );
    }
    final String address = request.clientAddress(trustedProxyHops);
    if (_leaving) {
      log.refused('leaving');
      return RelayReply.refused(
        HttpStatus.serviceUnavailable,
        'relay restarting',
      );
    }
    if (!counts.enter(address)) {
      log.refused('connections');
      return RelayReply.refused(
        HttpStatus.serviceUnavailable,
        'too many connections',
      );
    }
    final Socket socket;
    try {
      socket = await request.detach();
    } on Object catch (error) {
      counts.leave(address);
      log.failed(error);
      return null;
    }
    if (_leaving) {
      counts.leave(address);
      socket.destroy();
      return null;
    }
    socket.add(utf8.encode(_switchingProtocols(key)));
    final WebSocket webSocket = WebSocket.fromUpgradedSocket(
      GuardedSocket(socket, protocol.maximumMessage),
      serverSide: true,
    )..pingInterval = protocol.limits.pingInterval;
    final _Connection connection = open(
      WebSocketFrames(webSocket, socket),
      address,
    );
    _open.add(connection);
    connection.listen(
      webSocket,
      onFailed: log.failed,
      onDone: () {
        counts.leave(address);
        _open.remove(connection);
      },
    );
    return null;
  }

  static String _switchingProtocols(String key) {
    final Digest accept = sha1.convert(
      utf8.encode('${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11'),
    );
    return 'HTTP/1.1 101 Switching Protocols\r\n'
        'Upgrade: websocket\r\n'
        'Connection: Upgrade\r\n'
        'Sec-WebSocket-Accept: ${base64.encode(accept.bytes)}\r\n\r\n';
  }
}

typedef _Open = _Connection Function(
  ChannelQueue queue,
  String address,
  String? origin,
);

/// One of the two protocols on this relay.
final class _Protocol {
  final RelayLimits limits;

  /// A message announced as larger than this ends its connection unread.
  final int maximumMessage;
  final _Open server;
  final _Open page;

  /// Open connections of pages.
  final ConnectionCounts pages;

  _Protocol({
    required this.limits,
    required this.maximumMessage,
    required this.server,
    required this.page,
  }) : pages = ConnectionCounts(
         maximum: limits.maxApps,
         maximumPerAddress: limits.maxAppConnectionsPerAddress,
       );
}

/// One open WebSocket.
final class _Connection {
  final ChannelQueue queue;
  final SocketSession _session;

  /// Close code when the relay stops.
  final int stopCode;

  /// Reads nothing more while the queue is congested, so that a burst of
  /// requests cannot overflow it with answers.
  final bool waitsForReader;

  const _Connection(
    this.queue,
    this._session,
    this.stopCode, {
    this.waitsForReader = false,
  });

  /// Closes with the code that makes the other side come back at once.
  Future<void> sendAway() => queue.closeNow(stopCode, 'relay restarting');

  void listen(
    WebSocket socket, {
    required void Function(Object error) onFailed,
    required void Function() onDone,
  }) {
    late final StreamSubscription<Object?> frames;

    void fail(Object error) {
      onFailed(error);
      _session.onDone();
      unawaited(
        queue.closeNow(WebSocketStatus.internalServerError, 'relay error'),
      );
    }

    frames = socket.listen(
      (Object? message) {
        try {
          if (message is! String) return _session.onBinary();
          final Future<void>? taken = _session.onText(message);
          if (taken is Future<void>) {
            frames.pause(taken.onError((Object error, _) => fail(error)));
          } else if (waitsForReader && queue.congested) {
            frames.pause(queue.whenDrained());
          }
        } on Object catch (error) {
          fail(error);
        }
      },
      onDone: () {
        onDone();
        queue.markClosed();
        _session.onDone();
      },
    );
  }
}
