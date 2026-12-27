import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:editor_relay/editor_relay.dart';

import 'memory_socket.dart';
import 'support.dart';

/// An upgrade the relay answered with something else than 101.
final class RefusedUpgrade implements Exception {
  final int status;

  const RefusedUpgrade(this.status);
}

/// Bytes on an upgraded connection, for frames no WebSocket library sends.
typedef RawPeer = ({void Function(List<int>) add, Future<void> closed});

/// One relay under test, reached in memory or through a loopback port.
abstract interface class RelayHarness {
  Future<Peer> connect(String path, {String? origin, String? forwardedFor});

  Future<RawPeer> connectRaw(String path);

  /// The status and JSON body of a plain request.
  Future<(int, Map<String, Object?>)> get(
    String path, {
    Map<String, String> headers,
  });

  /// The status and text of a plain request.
  Future<(int, String)> getText(String path);

  Future<void> stop();
}

/// Starts a relay for one test, with the limits and origins it needs.
typedef StartRelay = Future<RelayHarness> Function({
  RelayLimits limits,
  RelayLimits reactLimits,
  Iterable<String> origins,
  int trustedProxyHops,
  RelayLog? log,
  String? revision,
});

/// The caller's side of one WebSocket.
final class Peer {
  final WebSocket _socket;

  /// The caller's end when the relay runs in memory.
  final MemorySocket? memory;
  final List<String> _frames = <String>[];
  final List<Completer<String>> _waiting = <Completer<String>>[];
  final Completer<int?> _closed = Completer<int?>();

  Peer(this._socket, {this.memory}) {
    _socket.listen(
      (Object? frame) {
        if (_waiting.isEmpty) {
          _frames.add(frame! as String);
        } else {
          _waiting.removeAt(0).complete(frame! as String);
        }
      },
      onDone: () {
        _closed.complete(_socket.closeCode);
        for (final Completer<String> waiter in _waiting) {
          waiter.completeError(StateError('closed'));
        }
      },
    );
  }

  /// The close code once the connection ended.
  Future<int?> get ended => _closed.future;

  /// [ended], within a time a test can wait.
  Future<int?> get closed => ended.timeout(const Duration(seconds: 5));

  void sendText(String text) => _socket.add(text);

  void sendBinary(List<int> bytes) => _socket.add(bytes);

  void send(Map<String, Object?> frame) => sendText(jsonEncode(frame));

  void sendReact(ReactFrame frame) => sendText(frame.encode());

  Future<String> nextText() {
    if (_frames.isNotEmpty) return Future<String>.value(_frames.removeAt(0));
    if (_closed.isCompleted) {
      return Future<String>.error(StateError('closed'));
    }
    final Completer<String> waiter = Completer<String>();
    _waiting.add(waiter);
    return waiter.future.timeout(const Duration(seconds: 5));
  }

  Future<Map<String, Object?>> next() async =>
      jsonDecode(await nextText()) as Map<String, Object?>;

  Future<ReactFrame> nextReact() async => ReactFrame.decode(await nextText())!;

  Future<void> close() => _socket.close();

  /// Answers the relay's challenge as [server].
  Future<void> register(TestServer server) async {
    final Map<String, Object?> challenge = await next();
    sendText(await server.register(challenge['nonce']! as String));
    final Map<String, Object?> answer = await next();
    if (answer['fingerprint'] != server.fingerprint) {
      throw StateError('$answer');
    }
  }

  /// Answers the challenge of React's part as [server].
  Future<ReactFrame> registerReact(TestServer server) async {
    final ReactFrame challenge = await nextReact();
    sendReact(
      await server.reactRegister(challenge.payload!['nonce']! as String),
    );
    final ReactFrame answer = await nextReact();
    if (answer.type != ReactFrameType.registered) {
      throw StateError(answer.encode());
    }
    return answer;
  }
}

Map<String, String> _upgradeHeaders({String? origin, String? forwardedFor}) =>
    <String, String>{
      'connection': 'keep-alive, Upgrade',
      'upgrade': 'websocket',
      'sec-websocket-version': '13',
      'sec-websocket-key': 'dGhlIHNhbXBsZSBub25jZQ==',
      'origin': ?origin,
      'x-forwarded-for': ?forwardedFor,
    };

RelayService _service({
  required RelayLimits limits,
  required RelayLimits reactLimits,
  required Iterable<String> origins,
  required int trustedProxyHops,
  required RelayLog? log,
  required String? revision,
}) => RelayService(
  log: log ?? RelayLog((String line) {}),
  limits: limits,
  reactLimits: reactLimits,
  allowedAppOrigins: origins,
  trustedProxyHops: trustedProxyHops,
  revision: revision,
);

/// A [RelayService] fed by [MemorySocket]s.
final class MemoryHarness implements RelayHarness {
  final RelayService service;

  MemoryHarness(this.service);

  static Future<RelayHarness> start({
    RelayLimits limits = const RelayLimits(),
    RelayLimits reactLimits = RelayLimits.react,
    Iterable<String> origins = defaultAllowedAppOrigins,
    int trustedProxyHops = 1,
    RelayLog? log,
    String? revision,
  }) async => MemoryHarness(
    _service(
      limits: limits,
      reactLimits: reactLimits,
      origins: origins,
      trustedProxyHops: trustedProxyHops,
      log: log,
      revision: revision,
    ),
  );

  Future<MemorySocket> _open(
    String path, {
    String? origin,
    String? forwardedFor,
  }) async {
    final (MemorySocket relay, MemorySocket caller) = MemorySocket.pair();
    final RelayReply? reply = await service.handle(
      RelayRequest(
        method: 'GET',
        path: path,
        headers: _upgradeHeaders(origin: origin, forwardedFor: forwardedFor),
        peer: '127.0.0.1',
        detach: () async => relay,
      ),
    );
    if (reply != null) throw RefusedUpgrade(reply.status);
    final String head = await caller.head;
    if (!head.startsWith('HTTP/1.1 101 ') ||
        !head.contains('s3pPLMBiTxaQ9kYGzzhZRbK+xOo=')) {
      throw StateError(head);
    }
    return caller;
  }

  @override
  Future<Peer> connect(
    String path, {
    String? origin,
    String? forwardedFor,
  }) async {
    final MemorySocket caller = await _open(
      path,
      origin: origin,
      forwardedFor: forwardedFor,
    );
    return Peer(
      WebSocket.fromUpgradedSocket(caller, serverSide: false),
      memory: caller,
    );
  }

  @override
  Future<RawPeer> connectRaw(String path) async {
    final MemorySocket caller = await _open(path);
    final Future<void> closed = caller.drain<void>();
    return (add: caller.add, closed: closed);
  }

  Future<(int, String)> _ask(String path, Map<String, String> headers) async {
    final RelayReply reply = (await service.handle(
      RelayRequest(
        method: 'GET',
        path: path,
        headers: headers,
        peer: '127.0.0.1',
        detach: () => throw StateError('no upgrade'),
      ),
    ))!;
    return (reply.status, reply.body);
  }

  @override
  Future<(int, Map<String, Object?>)> get(
    String path, {
    Map<String, String> headers = const <String, String>{},
  }) async => _json(await _ask(path, headers));

  @override
  Future<(int, String)> getText(String path) =>
      _ask(path, const <String, String>{});

  @override
  Future<void> stop() => service.close();
}

(int, Map<String, Object?>) _json((int, String) answer) =>
    (answer.$1, jsonDecode(answer.$2) as Map<String, Object?>);

/// A [RelayServer] with the HTTP server and client of `dart:io` on both ends.
final class HttpHarness implements RelayHarness {
  final RelayServer server;
  final Future<Socket> Function() _dial;

  /// Reaches [server] whatever address it is given.
  final HttpClient client = HttpClient();

  HttpHarness._(this.server, this._dial) {
    client.connectionFactory = (Uri url, String? host, int? port) async =>
        ConnectionTask.fromSocket<Socket>(_dial(), () {});
  }

  /// Listens on a free loopback port.
  static Future<RelayHarness> listen({
    RelayLimits limits = const RelayLimits(),
    RelayLimits reactLimits = RelayLimits.react,
    Iterable<String> origins = defaultAllowedAppOrigins,
    int trustedProxyHops = 1,
    RelayLog? log,
    String? revision,
  }) async {
    final RelayServer server = await RelayServer.start(
      _service(
        limits: limits,
        reactLimits: reactLimits,
        origins: origins,
        trustedProxyHops: trustedProxyHops,
        log: log,
        revision: revision,
      ),
      port: 0,
      address: '127.0.0.1',
    );
    final int port = server.port;
    return HttpHarness._(server, () => Socket.connect('127.0.0.1', port));
  }

  /// Opens no port: the connections stay in this process.
  static Future<RelayHarness> inMemory({
    RelayLimits limits = const RelayLimits(),
    RelayLimits reactLimits = RelayLimits.react,
    Iterable<String> origins = defaultAllowedAppOrigins,
    int trustedProxyHops = 1,
    RelayLog? log,
    String? revision,
  }) async {
    final MemoryServerSocket listener = MemoryServerSocket();
    return HttpHarness._(
      RelayServer(
        _service(
          limits: limits,
          reactLimits: reactLimits,
          origins: origins,
          trustedProxyHops: trustedProxyHops,
          log: log,
          revision: revision,
        ),
        HttpServer.listenOn(listener),
      ),
      listener.dial,
    );
  }

  @override
  Future<Peer> connect(
    String path, {
    String? origin,
    String? forwardedFor,
  }) async {
    try {
      return Peer(
        await WebSocket.connect(
          'ws://127.0.0.1$path',
          headers: <String, Object>{
            'Origin': ?origin,
            'X-Forwarded-For': ?forwardedFor,
          },
          customClient: client,
        ),
      );
    } on WebSocketException catch (error) {
      throw RefusedUpgrade(error.httpStatusCode ?? 0);
    }
  }

  @override
  Future<RawPeer> connectRaw(String path) async {
    final Socket socket = await _dial();
    final BytesBuilder received = BytesBuilder();
    final Completer<void> upgraded = Completer<void>();
    final Completer<void> closed = Completer<void>();
    socket.listen(
      (Uint8List bytes) {
        received.add(bytes);
        final String text = latin1.decode(received.toBytes());
        if (!upgraded.isCompleted && text.contains('\r\n\r\n')) {
          upgraded.complete();
        }
      },
      onDone: () {
        if (!closed.isCompleted) closed.complete();
      },
      onError: (Object error) {
        if (!closed.isCompleted) closed.complete();
      },
    );
    // A write after the relay cut the connection may report a reset here.
    unawaited(socket.done.then((_) {}, onError: (Object error) {}));
    socket.write(
      <String>[
        'GET $path HTTP/1.1',
        'host: 127.0.0.1',
        for (final MapEntry<String, String> header in _upgradeHeaders().entries)
          '${header.key}: ${header.value}',
        '\r\n',
      ].join('\r\n'),
    );
    await upgraded.future.timeout(const Duration(seconds: 5));
    return (add: socket.add, closed: closed.future);
  }

  Future<(int, String)> _ask(String path, Map<String, String> headers) async {
    final HttpClientRequest request = await client.getUrl(
      Uri.parse('http://127.0.0.1$path'),
    );
    headers.forEach(request.headers.set);
    final HttpClientResponse response = await request.close();
    return (response.statusCode, await utf8.decodeStream(response));
  }

  @override
  Future<(int, Map<String, Object?>)> get(
    String path, {
    Map<String, String> headers = const <String, String>{},
  }) async => _json(await _ask(path, headers));

  @override
  Future<(int, String)> getText(String path) =>
      _ask(path, const <String, String>{});

  @override
  Future<void> stop() async {
    await server.close();
    client.close(force: true);
  }
}

/// Retries [attempt] until it succeeds or two seconds pass.
Future<T> eventually<T>(FutureOr<T> Function() attempt) async {
  final Stopwatch clock = Stopwatch()..start();
  while (true) {
    try {
      return await attempt();
    } on Object {
      if (clock.elapsed > const Duration(seconds: 2)) rethrow;
      await Future<void>.delayed(const Duration(milliseconds: 10));
    }
  }
}
