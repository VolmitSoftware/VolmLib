import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'support.dart';

/// One React server and its session, registered or not.
final class _Agent {
  final ReactFakeSink sink = ReactFakeSink();
  late final ReactAgentSession session;

  _Agent(ReactBroker broker) {
    session = ReactAgentSession(
      broker: broker,
      verifier: ReactVerifier(),
      sink: sink,
    );
  }

  String get nonce => sink.sent.first.payload!['nonce']! as String;

  Future<void> send(ReactFrame frame) async => session.onText(frame.encode());
}

/// One page and its session.
final class _Page {
  final ReactFakeSink sink = ReactFakeSink();
  late final ReactAppSession session;

  _Page(ReactBroker broker, String serverId, {String? address}) {
    session = ReactAppSession(broker: broker, sink: sink, address: address);
    send(ReactFrame(type: ReactFrameType.subscribe, serverId: serverId));
  }

  void send(ReactFrame frame) => session.onText(frame.encode());
}

void main() {
  late TestServer identity;
  late String id;
  late ReactBroker broker;
  late _Agent agent;

  setUpAll(() async {
    identity = await TestServer.create();
    id = identity.reactId;
  });

  Future<void> use(RelayLimits limits) async {
    broker = ReactBroker(limits: limits);
    agent = _Agent(broker);
    addTearDown(agent.session.onDone);
    await agent.send(await identity.reactRegister(agent.nonce));
    expect(broker.isOnline(id), isTrue);
    agent.sink.sent.clear();
  }

  _Page page({String? address}) {
    final _Page page = _Page(broker, id, address: address);
    addTearDown(page.session.onDone);
    return page;
  }

  /// Sends one request of [from] and answers it with [status].
  Future<void> ask(
    _Page from,
    String path, {
    int status = 200,
    Map<String, Object?> headers = const <String, Object?>{
      'Authorization': 'Bearer t',
    },
    String method = 'GET',
  }) async {
    from.send(
      reactRoute(
        'r${from.sink.sent.length}',
        serverId: id,
        path: path,
        headers: headers,
        method: method,
      ),
    );
    await agent.send(
      reactReply(agent.sink.sent.last.requestId!, serverId: id, status: status),
    );
    expect(from.sink.sent.last.payload!['status'], status);
  }

  group('servers', () {
    test('should be registered by their signature', () async {
      await use(RelayLimits.react);
      expect(agent.sink.closed, isFalse);
      agent.session.onDone();
      expect(broker.isOnline(id), isFalse);
    });

    test('should be refused with a signature of another nonce', () async {
      final ReactBroker empty = ReactBroker();
      final _Agent first = _Agent(empty);
      final _Agent second = _Agent(empty);
      addTearDown(first.session.onDone);
      await second.send(await identity.reactRegister(first.nonce));
      expect(empty.isOnline(id), isFalse);
      expect(second.sink.closeMessage, 'agent handshake verification failed');
    });

    test('should be refused under an id that is not their key\'s', () async {
      final ReactBroker empty = ReactBroker();
      final _Agent wrong = _Agent(empty);
      final ReactFrame register = await identity.reactRegister(wrong.nonce);
      await wrong.send(
        ReactFrame(
          type: ReactFrameType.register,
          serverId: 'f' * 64,
          payload: register.payload,
        ),
      );
      expect(empty.onlineCount, 0);
      expect(
        wrong.sink.closeMessage,
        'agent registration serverId does not match its public key',
      );
    });

    test('should be closed when they break the order of frames', () async {
      final _Agent early = _Agent(ReactBroker());
      await early.send(reactReply('x'));
      expect(
        early.sink.closeMessage,
        'agent must register before routing frames',
      );

      await use(RelayLimits.react);
      await agent.send(
        await identity.reactRegister(ReactVerifier().issueNonce()),
      );
      expect(
        agent.sink.closeMessage,
        'registered agent sent an unsupported frame type',
      );
      expect(broker.isOnline(id), isFalse);
    });

    test('should be refused once the relay has its maximum', () async {
      await use(const RelayLimits(maxAgents: 1));
      final TestServer other = await TestServer.create();
      final _Agent late = _Agent(broker);
      await late.send(await other.reactRegister(late.nonce));
      expect(late.sink.closeMessage, 'the relay is full');

      final _Agent again = _Agent(broker);
      addTearDown(again.session.onDone);
      await again.send(await identity.reactRegister(again.nonce));
      expect(again.sink.closed, isFalse, reason: 'the same server comes back');
      expect(agent.sink.closeMessage, 'replaced by new registration');
      agent.session.onDone();
      expect(broker.isOnline(id), isTrue);
    });
  });

  group('signing in', () {
    test('should take a 2xx answer to a route that needs a token', () async {
      await use(RelayLimits.react);
      for (final String path in <String>[
        '/api/v1/identity',
        '/api/v1/metrics',
        '/api/v1/metrics?compact=1',
        '/api/v1/whoami',
        '/api/v1/network/servers/lobby%201/api/v1/identity',
      ]) {
        final _Page from = page();
        await ask(from, path);
        expect(broker.isSignedIn(from.sink), isTrue, reason: path);
      }
    });

    test('should take nothing a stranger can reach', () async {
      await use(RelayLimits.react);
      final _Page from = page();
      for (final String path in <String>[
        '/api/v1/ping',
        '/api/v1/ping?x=/api/v1/identity',
        '/api/v1/%70ing',
        '/api/v1/pair',
        '/api/v1/network/servers/lobby/api/v1/ping',
        '/api/v1/identity/',
        '/api/v1/ping/../identity',
      ]) {
        await ask(from, path);
        expect(broker.isSignedIn(from.sink), isFalse, reason: path);
      }
      await ask(from, '/api/v1/pair', method: 'POST');
      await ask(from, '/api/v1/identity', headers: const <String, Object?>{});
      await ask(
        from,
        '/api/v1/identity',
        headers: const <String, Object?>{'Authorization': 'Bearer '},
      );
      await ask(from, '/api/v1/identity', status: 401);
      expect(broker.isSignedIn(from.sink), isFalse);
    });

    test('should count every page that shares a metrics answer', () async {
      await use(RelayLimits.react);
      final List<_Page> pages = <_Page>[page(), page()];
      for (final _Page each in pages) {
        each.send(
          reactRoute('m', serverId: id, path: '/api/v1/metrics?compact=1'),
        );
      }
      expect(agent.sink.sent, hasLength(1));
      await agent.send(reactReply(agent.sink.sent.single.requestId!));
      for (final _Page each in pages) {
        expect(broker.isSignedIn(each.sink), isTrue);
      }
    });
  });

  group('limits', () {
    test('should bound pages that did not sign in', () async {
      await use(
        const RelayLimits(
          maxAppsSigningInPerServer: 3,
          maxAppsSigningInPerAddressPerServer: 2,
          maxAppsPerAddressPerServer: 3,
          maxAppsPerServer: 5,
        ),
      );
      final _Page first = page(address: '2001:db8:1:2::1');
      page(address: '2001:db8:1:2::2');
      final _Page third = page(address: '2001:db8:1:2::3');
      expect(third.sink.closeMessage, 'too many connections to this server');
      expect(broker.appCount, 2);

      await ask(first, '/api/v1/identity');
      expect(page(address: '2001:db8:1:2::3').sink.closed, isFalse);
      expect(
        page(address: '2001:db8:1:2::4').sink.closed,
        isTrue,
        reason: 'three from one address',
      );
      expect(page(address: '203.0.113.1').sink.closed, isFalse);
      expect(
        page(address: '203.0.113.2').sink.closed,
        isTrue,
        reason: 'three sign in at once',
      );
    });

    test('should refuse routes for a server that reads too slowly', () async {
      await use(const RelayLimits(maxQueuedBytes: 1 << 20));
      final _Page from = page();
      agent.sink.queuedBytes = 1 << 20;
      from.send(reactRoute('r1', serverId: id));
      expect(agent.sink.sent, isEmpty);
      expect(from.sink.sent.last.payload, <String, Object?>{
        'status': 503,
        'body': <String, Object?>{
          'error': <String, Object?>{
            'code': 'relay_busy',
            'message': 'server connection is too slow',
          },
        },
      });
    });

    test('should close a page that breaks the protocol', () async {
      await use(RelayLimits.react);
      final _Page wrongServer = page()
        ..send(reactRoute('r1', serverId: 'f' * 64));
      expect(
        wrongServer.sink.closeMessage,
        'app sent an invalid routed request',
      );
      final _Page badId = _Page(broker, 'not-an-id');
      expect(
        badId.sink.closeMessage,
        'app must subscribe with a valid serverId',
      );
      final _Page binary = page()..session.onBinary();
      expect(binary.sink.closeMessage, 'binary frames are not supported');
      final _Page garbage = page()..session.onText('{"type":');
      expect(garbage.sink.closeMessage, 'malformed relay frame');
      expect(broker.appCount, 0);
    });
  });
}
