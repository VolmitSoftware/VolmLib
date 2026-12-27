import 'dart:async';
import 'dart:convert';

import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'relay_harness.dart';
import 'support.dart';

const String reactPage = 'https://react.volmitsoftware.com';

/// Everything `/react/agent` and `/react/app` do, for a relay from [start].
/// The frames are the ones released React servers and pages speak.
void reactCases(StartRelay start) {
  late RelayHarness relay;
  late TestServer identity;
  late String id;

  setUpAll(() async {
    identity = await TestServer.create();
    id = identity.reactId;
  });

  Future<void> use({
    RelayLimits limits = const RelayLimits(),
    RelayLimits reactLimits = RelayLimits.react,
  }) async {
    relay = await start(limits: limits, reactLimits: reactLimits);
    addTearDown(relay.stop);
  }

  Future<Peer> server() async {
    final Peer peer = await relay.connect('/react/agent');
    await peer.registerReact(identity);
    return peer;
  }

  Future<Peer> page() async {
    final Peer peer = await relay.connect('/react/app', origin: reactPage);
    peer.sendReact(ReactFrame(type: ReactFrameType.subscribe, serverId: id));
    return peer;
  }

  Future<Map<String, Object?>> health() async =>
      (await relay.get('/healthz')).$2['react']! as Map<String, Object?>;

  test('should relay a request and its answer for React', () async {
    await use();
    final Peer agent = await relay.connect('/react/agent');
    final ReactFrame registered = await agent.registerReact(identity);
    expect(registered.toJson(), <String, Object?>{
      'type': 'registered',
      'serverId': id,
      'payload': <String, Object?>{
        'maxFrameBytes': 1048576,
        'requestTimeoutMillis': 10000,
      },
    });
    final Peer app = await page();
    expect(
      await app.nextText(),
      '{"type":"status","serverId":"$id","online":true,'
      '"payload":{"online":true,"requestTimeoutMillis":10000}}',
    );

    app.sendReact(reactRoute('r1', serverId: id));
    final ReactFrame routed = await agent.nextReact();
    expect(routed.type, ReactFrameType.route);
    expect(routed.serverId, id);
    expect(routed.requestId, isNot('r1'));
    expect(routed.payload, <String, Object?>{
      'method': 'GET',
      'path': '/api/v1/identity',
      'headers': <String, Object?>{'Authorization': 'Bearer test'},
    }, reason: 'nothing is added to what the page asked');

    agent.sendReact(reactReply(routed.requestId!, serverId: id));
    expect((await app.nextReact()).toJson(), <String, Object?>{
      'type': 'data',
      'serverId': id,
      'requestId': 'r1',
      'payload': <String, Object?>{
        'status': 200,
        'body': <String, Object?>{'ok': true},
      },
    });
    expect(await health(), <String, Object?>{
      'servers': 1,
      'apps': 1,
      'pending': 0,
    });
  });

  test('should keep React and the editors apart', () async {
    await use();
    final Peer editorServer = await relay.connect('/agent');
    await editorServer.register(identity);
    final Peer app = await page();
    expect((await app.nextReact()).online, isFalse);
    final Peer editor = await relay.connect('/app', origin: reactPage);
    editor.send(subscribe(identity.fingerprint));
    expect((await editor.next())['online'], isTrue);
  });

  test(
    'should close a React server with a signature that is not its',
    () async {
      await use();
      final Peer agent = await relay.connect('/react/agent');
      await agent.next();
      agent.sendReact(
        ReactFrame(
          type: ReactFrameType.register,
          serverId: id,
          payload: <String, Object?>{
            'pubKey': encodeBase64Url(identity.spkiKey),
            'sig': encodeBase64Url(List<int>.filled(64, 0xff)),
          },
        ),
      );
      expect(await agent.next(), <String, Object?>{
        'type': 'error',
        'payload': <String, Object?>{
          'message': 'agent handshake verification failed',
        },
      });
      expect(await agent.closed, 4008);

      final Peer app = await page();
      expect((await app.nextReact()).online, isFalse);
      final ReactFrame offline = await app.nextReact();
      expect(offline.type, ReactFrameType.error);
      expect(offline.payload, <String, Object?>{
        'code': 'server_offline',
        'message': 'server offline',
      });
    },
  );

  test('should keep two pages with the same request id apart', () async {
    await use();
    final Peer agent = await server();
    final Map<String, Peer> pages = <String, Peer>{
      'A': await page(),
      'B': await page(),
    };
    for (final MapEntry<String, Peer> entry in pages.entries) {
      expect((await entry.value.nextReact()).online, isTrue);
      entry.value.sendReact(
        reactRoute(
          'same-id',
          serverId: id,
          headers: <String, Object?>{'X-Caller': entry.key},
        ),
      );
    }
    final Map<String, String> asked = <String, String>{};
    for (int index = 0; index < 2; index++) {
      final ReactFrame route = await agent.nextReact();
      final Map<String, Object?> headers =
          route.payload!['headers']! as Map<String, Object?>;
      asked[headers['X-Caller']! as String] = route.requestId!;
    }
    expect(asked.values.toSet(), hasLength(2));
    for (final String caller in <String>['B', 'A']) {
      agent.sendReact(
        reactReply(
          asked[caller]!,
          serverId: id,
          body: <String, Object?>{'caller': caller},
        ),
      );
    }
    for (final String caller in <String>['A', 'B']) {
      final ReactFrame answer = await pages[caller]!.nextReact();
      expect(answer.requestId, 'same-id');
      expect(answer.payload!['body'], <String, Object?>{'caller': caller});
    }
  });

  test('should close React connections that do not say who they are', () async {
    await use(
      reactLimits: const RelayLimits(
        handshakeTimeout: Duration(milliseconds: 40),
        subscriptionTimeout: Duration(milliseconds: 40),
      ),
    );
    final Peer agent = await relay.connect('/react/agent');
    expect((await agent.nextReact()).type, ReactFrameType.challenge);
    expect(
      (await agent.nextReact()).payload!['message'],
      'agent handshake timed out',
    );
    expect(await agent.closed, 4008);
    final Peer app = await relay.connect('/react/app', origin: reactPage);
    expect(
      (await app.nextReact()).payload!['message'],
      'app subscription timed out',
    );
    expect(await app.closed, 4008);
  });

  test('should close a page the server gave no 2xx in time', () async {
    await use(
      reactLimits: const RelayLimits(
        signInTimeout: Duration(milliseconds: 500),
      ),
    );
    final Peer agent = await server();
    final Peer stranger = await page();
    final Peer signedIn = await page();
    for (final (Peer peer, int status) in <(Peer, int)>[
      (stranger, 401),
      (signedIn, 200),
    ]) {
      expect((await peer.nextReact()).online, isTrue);
      peer.sendReact(reactRoute('r1', serverId: id));
      final ReactFrame route = await agent.nextReact();
      agent.sendReact(
        reactReply(route.requestId!, serverId: id, status: status),
      );
      expect((await peer.nextReact()).payload!['status'], status);
    }
    expect(await stranger.next(), <String, Object?>{
      'type': 'error',
      'payload': <String, Object?>{'message': 'app did not sign in in time'},
    });
    expect(await stranger.closed, 4008);
    expect((await health())['apps'], 1);
    signedIn.sendReact(reactRoute('r2', serverId: id));
    expect((await agent.nextReact()).type, ReactFrameType.route);
  });

  test('should say why it refuses a frame that is too large', () async {
    await use(reactLimits: const RelayLimits(maxFrameBytes: 1024));
    final Peer app = await relay.connect('/react/app', origin: reactPage);
    app.send(<String, Object?>{
      'type': 'subscribe',
      'serverId': id,
      'payload': <String, Object?>{'padding': 'x' * 1024},
    });
    expect(
      (await app.nextReact()).payload!['message'],
      'frame size limit exceeded',
    );
    expect(await app.closed, 4008);
  });

  test('should send React the restart code when it stops', () async {
    await use();
    final Peer agent = await server();
    final Peer app = await page();
    expect((await app.nextReact()).online, isTrue);
    await relay.stop();
    expect(await agent.closed, 4012);
    expect(await app.closed, 4012);
    await expectLater(app.next(), throwsStateError, reason: 'no offline first');
  });

  test('should answer routes for an absent server with a code', () async {
    await use();
    final Peer app = await page();
    expect((await app.nextReact()).online, isFalse);
    await app.nextReact();
    app.sendReact(reactRoute('r1', serverId: id));
    expect((await app.nextReact()).payload, <String, Object?>{
      'status': 503,
      'body': <String, Object?>{
        'error': <String, Object?>{
          'code': 'server_offline',
          'message': 'server offline',
        },
      },
    });
  });

  test('should tell pages when the server goes and comes back', () async {
    await use();
    final Peer agent = await server();
    final Peer app = await page();
    expect((await app.nextReact()).online, isTrue);
    await agent.close();
    expect(
      await app.nextText(),
      '{"type":"status","serverId":"$id","online":false,'
      '"payload":{"online":false,"requestTimeoutMillis":10000}}',
    );
    await server();
    final ReactFrame online = await app.nextReact();
    expect(online.type, ReactFrameType.status);
    expect(online.online, isTrue);
  });

  test('should answer routes over the rate with 429 and stay open', () async {
    await use(
      reactLimits: const RelayLimits(
        maxAppMessagesPerWindow: 2,
        messageRateWindow: Duration(minutes: 1),
      ),
    );
    final Peer agent = await server();
    final Peer app = await page();
    expect((await app.nextReact()).online, isTrue);
    app.sendReact(reactRoute('r1', serverId: id));
    final ReactFrame routed = await agent.nextReact();
    agent.sendReact(reactReply(routed.requestId!, serverId: id));
    expect((await app.nextReact()).payload!['status'], 200);

    app.sendReact(reactRoute('r2', serverId: id));
    expect(
      await app.nextText(),
      '{"type":"data","serverId":"$id","requestId":"r2","payload":'
      '{"status":429,"body":{"error":{"code":"relay_rate_limited",'
      '"message":"relay rate limit exceeded"}}}}',
    );
    app
      ..sendReact(ReactFrame(type: ReactFrameType.subscribe, serverId: id))
      ..sendReact(reactRoute('r3', serverId: id));
    final ReactFrame third = await app.nextReact();
    expect(third.requestId, 'r3');
    expect(third.payload!['status'], 429);
    expect(await health(), <String, Object?>{
      'servers': 1,
      'apps': 1,
      'pending': 0,
    });
  });

  test('should close a React server over its message rate', () async {
    await use(
      reactLimits: const RelayLimits(
        maxAgentMessagesPerWindow: 1,
        messageRateWindow: Duration(minutes: 1),
      ),
    );
    final Peer agent = await server();
    agent.sendReact(reactReply('unsolicited', serverId: id));
    expect(
      (await agent.nextReact()).payload!['message'],
      'message rate limit exceeded',
    );
    expect(await agent.closed, 4008);
  });

  for (final int burst in <int>[300, 1000]) {
    test('should answer each of $burst routes in one burst', () async {
      await use();
      final Peer agent = await server();
      final Peer app = await page();
      expect((await app.nextReact()).online, isTrue);
      unawaited(() async {
        try {
          while (true) {
            final ReactFrame route = await agent.nextReact();
            agent.sendReact(reactReply(route.requestId!, serverId: id));
          }
        } on Object {
          // The test ended.
        }
      }());
      for (int index = 0; index < burst; index++) {
        app.sendReact(reactRoute('burst-$index', serverId: id));
      }
      final Map<String, int> statuses = <String, int>{};
      int overRate = 0;
      for (int index = 0; index < burst; index++) {
        final ReactFrame reply = await app.nextReact();
        expect(statuses.containsKey(reply.requestId), isFalse);
        statuses[reply.requestId!] = reply.payload!['status']! as int;
        if (jsonEncode(reply.payload).contains('relay rate limit exceeded')) {
          overRate++;
        }
      }
      expect(statuses, hasLength(burst));
      expect(statuses.values.toSet(), <int>{200, 429});
      expect(overRate, greaterThan(0));

      await Future<void>.delayed(const Duration(milliseconds: 1100));
      app.sendReact(reactRoute('after-burst', serverId: id));
      final ReactFrame after = await app.nextReact();
      expect(after.requestId, 'after-burst');
      expect(after.payload!['status'], 200);
    });
  }

  test('should keep a React server with 1000 waiting requests', () async {
    await use(
      reactLimits: const RelayLimits(
        maxAppMessagesPerWindow: 2000,
        maxPendingPerApp: 1000,
        maxAgentOutboundQueue: 4096,
      ),
    );
    final Peer agent = await server();
    final Peer app = await page();
    expect((await app.nextReact()).online, isTrue);
    for (int index = 0; index < 1000; index++) {
      app.sendReact(reactRoute('queued-$index', serverId: id));
    }
    final Set<String> routed = <String>{
      for (int index = 0; index < 1000; index++)
        (await agent.nextReact()).requestId!,
    };
    expect(routed, hasLength(1000));
    expect((await health())['pending'], 1000);
  });

  test('should let a page open all 100 servers of a network', () async {
    await use();
    final Peer proxy = await server();
    final List<Peer> pages = <Peer>[];
    for (int index = 0; index < 100; index++) {
      final Peer app = await page();
      expect((await app.nextReact()).online, isTrue, reason: '$index');
      app.sendReact(
        reactRoute(
          'r',
          serverId: id,
          path: '/api/v1/network/servers/lobby-$index/api/v1/identity',
        ),
      );
      proxy.sendReact(
        reactReply((await proxy.nextReact()).requestId!, serverId: id),
      );
      expect((await app.nextReact()).payload!['status'], 200);
      pages.add(app);
    }
    expect((await health())['apps'], 100);
  });
}
