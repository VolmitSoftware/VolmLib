import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'editor_cases.dart';
import 'react_cases.dart';
import 'relay_harness.dart';
import 'support.dart';

/// The whole relay without a port: requests and sockets live in memory.
void main() {
  group('editors', () => editorCases(MemoryHarness.start));
  group('React', () => reactCases(MemoryHarness.start));
  group('editors over HTTP', () => editorCases(HttpHarness.inMemory));
  group('React over HTTP', () => reactCases(HttpHarness.inMemory));

  Future<(MemoryHarness, Peer, Peer)> connected(RelayLimits limits) async {
    final MemoryHarness relay =
        await MemoryHarness.start(limits: limits) as MemoryHarness;
    addTearDown(relay.stop);
    final TestServer identity = await TestServer.create();
    final Peer agent = await relay.connect('/agent');
    await agent.register(identity);
    final Peer app = await relay.connect('/app', origin: page);
    app.send(subscribe(identity.fingerprint));
    await app.next();
    app.send(request(1, path: '/v1/events'));
    await agent.next();
    agent.send(response(1));
    await app.next();
    return (relay, agent, app);
  }

  Map<String, Object?> event(int size) => <String, Object?>{
    'type': 'event',
    'id': 1,
    'event': <String, Object?>{'type': 'change', 'text': 'x' * size},
  };

  test('should buffer no more than its bound for a slow browser', () async {
    final (MemoryHarness relay, Peer agent, Peer app) = await connected(
      const RelayLimits(maxFrameBytes: 100000, maxQueuedBytes: 1000000),
    );
    final int before = app.memory!.received;
    app.memory!.hold();
    for (int index = 0; index < 30; index++) {
      agent.send(event(90000));
    }
    expect(await agent.next(), <String, Object?>{
      'type': 'close',
      'id': 1,
    }, reason: 'the page is gone once its queue is full');
    expect(app.memory!.received - before, lessThan(200000));
    app.memory!.release();
    expect((await app.next())['type'], 'event');
    expect(await app.next(), containsPair('code', RelayErrorCode.queueFull));
    expect(await app.closed, policyCloseCode);
    expect((await relay.get('/healthz')).$2['apps'], 0);
  });

  test('should refuse requests for a server that reads too slowly', () async {
    final (_, Peer agent, Peer app) = await connected(
      const RelayLimits(maxFrameBytes: 100000, maxQueuedBytes: 250000),
    );
    agent.memory!.hold();
    for (int id = 2; id <= 6; id++) {
      app.send(<String, Object?>{
        ...request(id, method: 'POST', path: '/v1/changes'),
        'body': <String, Object?>{'text': 'x' * 90000},
      });
    }
    for (int id = 5; id <= 6; id++) {
      final Map<String, Object?> refused = await app.next();
      expect(refused['id'], id);
      expect(refused['status'], 503);
      expect(refused['body'], <String, Object?>{
        'error': <String, Object?>{
          'code': 'busy',
          'message': 'the server is too slow',
        },
      });
    }
    agent.memory!.release();
    for (int id = 2; id <= 4; id++) {
      expect((await agent.next())['type'], 'request');
      agent.send(response(id));
      expect((await app.next())['status'], 200);
    }
  });

  test('should end the slowest page when all queues are too long', () async {
    const RelayLimits limits = RelayLimits(
      maxFrameBytes: 100000,
      maxQueuedBytes: 400000,
      maxQueuedBytesTotal: 800000,
    );
    final MemoryHarness relay =
        await MemoryHarness.start(limits: limits) as MemoryHarness;
    addTearDown(relay.stop);
    final List<(Peer, Peer)> pairs = <(Peer, Peer)>[];
    for (int index = 0; index < 3; index++) {
      final TestServer identity = await TestServer.create();
      final Peer agent = await relay.connect('/agent');
      await agent.register(identity);
      final Peer app = await relay.connect('/app', origin: page);
      app.send(subscribe(identity.fingerprint));
      await app.next();
      app.send(request(1, path: '/v1/events'));
      await agent.next();
      agent.send(response(1));
      await app.next();
      app.memory!.hold();
      pairs.add((agent, app));
    }
    for (final (int index, int events) in <(int, int)>[
      (0, 3),
      (1, 4),
      (2, 2),
    ]) {
      for (int sent = 0; sent < events; sent++) {
        pairs[index].$1.send(event(89000));
      }
      await pumpEventQueue();
    }
    expect((await relay.get('/healthz')).$2['apps'], 2);
    expect(await pairs[1].$1.next(), <String, Object?>{
      'type': 'close',
      'id': 1,
    }, reason: 'the one with most waiting, not the last to send');
    pairs[1].$2.memory!.release();
    await pairs[1].$2.next();
    expect(
      await pairs[1].$2.next(),
      containsPair('code', RelayErrorCode.queueFull),
    );
    for (final (Peer _, Peer app) in pairs) {
      app.memory!.release();
    }
  });

  test('should stop although one connection takes no more bytes', () async {
    final (MemoryHarness relay, Peer agent, Peer app) = await connected(
      const RelayLimits(),
    );
    final int before = app.memory!.received;
    app.memory!.hold();
    agent.send(event(1000));
    await eventually(() => expect(app.memory!.received, greaterThan(before)));
    await relay.service.close(grace: const Duration(milliseconds: 50));
    expect(await agent.closed, 1001);
    app.memory!.release();
    await app.next();
    expect(await app.closed, 1001);
  });

  test('should count a fault by its type and keep running', () async {
    final List<String> lines = <String>[];
    final RelayService service = RelayService(log: RelayLog(lines.add));
    final RelayReply? reply = await service.handle(
      RelayRequest(
        method: 'GET',
        path: '/agent',
        headers: const <String, String>{
          'connection': 'Upgrade',
          'upgrade': 'websocket',
          'sec-websocket-version': '13',
          'sec-websocket-key': 'dGhlIHNhbXBsZSBub25jZQ==',
        },
        peer: '127.0.0.1',
        detach: () => throw StateError('203.0.113.9 is gone'),
      ),
    );
    expect(reply, isNull);
    service
      ..report()
      ..report();
    expect(lines, <String>[
      'servers=0 pages=0 react-servers=0 react-pages=0 failed-StateError=1',
    ]);
  });
}
