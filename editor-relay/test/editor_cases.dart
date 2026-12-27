import 'dart:typed_data';

import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'relay_harness.dart';
import 'support.dart';

const String page = 'https://gloss.volmitsoftware.com';

/// Everything `/agent`, `/app` and `/healthz` do, for a relay from [start].
void editorCases(StartRelay start) {
  late RelayHarness relay;

  Future<void> use({
    RelayLimits limits = const RelayLimits(),
    RelayLimits reactLimits = RelayLimits.react,
    RelayLog? log,
    String? revision,
  }) async {
    relay = await start(
      limits: limits,
      reactLimits: reactLimits,
      log: log,
      revision: revision,
    );
    addTearDown(relay.stop);
  }

  Future<Peer> server(TestServer identity) async {
    final Peer peer = await relay.connect('/agent');
    await peer.register(identity);
    return peer;
  }

  Future<Peer> browser(
    String fingerprint, {
    String origin = page,
    String? forwardedFor,
  }) async {
    final Peer peer = await relay.connect(
      '/app',
      origin: origin,
      forwardedFor: forwardedFor,
    );
    peer.send(subscribe(fingerprint));
    expect((await peer.next())['type'], 'subscribed');
    return peer;
  }

  Matcher refusedWith(int status) => throwsA(
    isA<RefusedUpgrade>().having(
      (RefusedUpgrade refusal) => refusal.status,
      'status',
      status,
    ),
  );

  for (final (String product, String origin) in <(String, String)>[
    ('gloss', 'https://gloss.volmitsoftware.com'),
    ('animus', 'https://animus-editor.web.app'),
    ('iris', 'https://iris-dimension-studio.firebaseapp.com'),
  ]) {
    test('should relay requests, answers and a stream for $product', () async {
      await use();
      final TestServer identity = await TestServer.create(product: product);
      final Peer agent = await server(identity);
      final Peer app = await relay.connect('/app', origin: origin);
      app.send(subscribe(identity.fingerprint));
      expect(await app.next(), <String, Object?>{
        'type': 'subscribed',
        'fingerprint': identity.fingerprint,
        'online': true,
      });

      app.sendText(fixtureText('relay/relay-request.0.json'));
      final Map<String, Object?> forwarded = await agent.next();
      expect(forwarded['id'], 1);
      expect(
        forwarded['body'],
        fixtureObject('relay/relay-request.0.json')['body'],
      );
      final Map<String, Object?> headers =
          forwarded['headers']! as Map<String, Object?>;
      expect(headers['Origin'], origin);
      expect(headers['X-Forwarded-For'], '127.0.0.1');
      final Map<String, Object?> answer = fixtureObject(
        'relay/relay-response.0.json',
      );
      agent.send(response(1, body: answer['body']));
      expect(await app.next(), answer);

      app.sendText(fixtureText('relay/relay-request.1.json'));
      expect((await agent.next())['path'], '/v1/events');
      agent.send(response(2));
      expect((await app.next())['status'], 200);
      final Map<String, Object?> event = fixtureObject(
        'relay/relay-event.0.json',
      );
      agent.send(<String, Object?>{
        'type': 'event',
        'id': 2,
        'event': event['event'],
      });
      expect(await app.next(), event);

      final (int status, Map<String, Object?> health) = await relay.get(
        '/healthz',
      );
      expect(status, 200);
      expect(health, <String, Object?>{
        'status': 'ok',
        'protocol': 1,
        'servers': 1,
        'apps': 1,
        'pending': 0,
        'streams': 1,
        'react': <String, Object?>{'servers': 0, 'apps': 0, 'pending': 0},
      });

      await app.close();
      expect(await agent.next(), <String, Object?>{'type': 'close', 'id': 2});
    });
  }

  test('should carry the largest pieces and uploads of Iris Studio', () async {
    await use();
    final TestServer identity = await TestServer.create(product: 'iris');
    final Peer agent = await server(identity);
    final Peer app = await browser(
      identity.fingerprint,
      origin: 'https://iris.volmitsoftware.com',
    );
    // 704 KiB of a pack in base64, and an apply body of 960 KiB.
    final String piece = 'A' * (939 * 1024);
    final String body = 'B' * (960 * 1024);

    app.send(request(1, path: '/v1/events?pack=pine%20coast', headers: _token));
    expect((await agent.next())['path'], '/v1/events?pack=pine%20coast');
    agent.send(response(1));
    expect((await app.next())['status'], 200);

    for (int id = 2; id <= 7; id++) {
      app.send(
        request(id, path: '/v1/packs/pine/part?piece=$id', headers: _token),
      );
    }
    for (int id = 2; id <= 7; id++) {
      final Map<String, Object?> asked = await agent.next();
      agent.send(
        response(
          asked['id']! as int,
          body: <String, Object?>{'content': piece},
        ),
      );
    }
    for (int id = 2; id <= 7; id++) {
      final Map<String, Object?> answer = await app.next();
      expect(answer['id'], id);
      expect((answer['body']! as Map<String, Object?>)['content'], piece);
    }

    app.send(<String, Object?>{
      ...request(8, method: 'POST', path: '/v1/packs/pine/apply'),
      'body': <String, Object?>{'archive': body},
    });
    final Map<String, Object?> upload = await agent.next();
    expect((upload['body']! as Map<String, Object?>)['archive'], body);
    agent.send(response(8, status: 202));
    expect((await app.next())['status'], 202);

    app.send(<String, Object?>{
      ...request(9, method: 'POST', path: '/v1/packs/pine/apply'),
      'body': <String, Object?>{'archive': 'C' * (1024 * 1024 - 170)},
    });
    expect(await app.next(), <String, Object?>{
      ...response(9, status: 413),
      'body': <String, Object?>{
        'error': <String, Object?>{
          'code': 'too-large',
          'message': 'the request is too large',
        },
      },
    }, reason: 'the headers the relay adds no longer fit');
  });

  test('should let a page open a new stream before it ends the old', () async {
    await use();
    final TestServer identity = await TestServer.create(product: 'iris');
    final Peer agent = await server(identity);
    final Peer app = await browser(identity.fingerprint);
    app.send(request(1, path: '/v1/events?pack=pine'));
    expect((await agent.next())['id'], 1);
    agent.send(response(1));
    await app.next();

    app.send(request(2, path: '/v1/events?pack=dunes'));
    expect((await agent.next())['path'], '/v1/events?pack=dunes');
    agent.send(response(2));
    await app.next();
    app.send(<String, Object?>{'type': 'close', 'id': 1});
    expect(await agent.next(), <String, Object?>{'type': 'close', 'id': 1});

    agent.send(<String, Object?>{
      'type': 'event',
      'id': 2,
      'event': <String, Object?>{'type': 'change'},
    });
    expect((await app.next())['id'], 2);
  });

  test('should let every hosted page in and nobody else', () async {
    await use();
    expect(defaultAllowedAppOrigins, hasLength(12));
    for (final String path in <String>['/app', '/react/app']) {
      for (final String origin in defaultAllowedAppOrigins) {
        await (await relay.connect(path, origin: origin)).close();
      }
      await expectLater(relay.connect(path), refusedWith(403));
      await expectLater(
        relay.connect(path, origin: 'https://evil.example'),
        refusedWith(403),
      );
    }
    for (final String path in <String>['/agent', '/react/agent']) {
      await expectLater(relay.connect(path, origin: page), refusedWith(403));
    }
  });

  test('should answer plain requests without an upgrade', () async {
    await use();
    expect((await relay.get('/agent')).$1, 400);
    expect((await relay.get('/app')).$1, 403);
    expect(
      (await relay.get('/app', headers: <String, String>{'origin': page})).$1,
      400,
    );
    for (final String path in <String>['/', '/react', '/v1/hello', '/app/']) {
      expect((await relay.get(path)).$1, 404, reason: path);
    }
  });

  test('should close a server that signs with another key', () async {
    await use();
    final TestServer identity = await TestServer.create();
    final TestServer other = await TestServer.create();
    final Peer agent = await relay.connect('/agent');
    final Map<String, Object?> challenge = await agent.next();
    agent.send(<String, Object?>{
      'type': 'register',
      'protocol': 1,
      'serverKey': identity.serverKey,
      'signature': await other.sign(challenge['nonce']! as String),
    });
    expect(
      await agent.next(),
      containsPair('code', RelayErrorCode.handshakeFailed),
    );
    expect(await agent.closed, policyCloseCode);
  });

  test('should hold frames back while a registration is checked', () async {
    await use();
    final TestServer identity = await TestServer.create();
    final Peer agent = await relay.connect('/agent');
    final Map<String, Object?> challenge = await agent.next();
    agent
      ..sendText(await identity.register(challenge['nonce']! as String))
      ..send(response(1));
    expect((await agent.next())['type'], 'registered');
  });

  test('should close connections that do not say who they are', () async {
    await use(
      limits: const RelayLimits(
        handshakeTimeout: Duration(milliseconds: 40),
        subscriptionTimeout: Duration(milliseconds: 40),
      ),
    );
    final Peer agent = await relay.connect('/agent');
    await agent.next();
    expect(await agent.next(), containsPair('code', RelayErrorCode.timeout));
    final Peer app = await relay.connect('/app', origin: page);
    expect(await app.next(), containsPair('code', RelayErrorCode.timeout));
    expect(await app.closed, policyCloseCode);
  });

  test('should close a browser that does not sign in on time', () async {
    await use(
      limits: const RelayLimits(signInTimeout: Duration(milliseconds: 40)),
    );
    final Peer app = await browser('sha256:${'c' * 64}');
    expect(await app.next(), containsPair('code', RelayErrorCode.timeout));
  });

  test('should close a browser over its message rate', () async {
    await use(
      limits: const RelayLimits(
        maxAppMessagesPerWindow: 5,
        messageRateWindow: Duration(minutes: 1),
      ),
    );
    final Peer app = await browser('sha256:${'c' * 64}');
    for (int index = 1; index <= 6; index++) {
      app.send(request(index));
    }
    for (int index = 1; index <= 4; index++) {
      expect((await app.next())['type'], 'response');
    }
    expect(await app.next(), containsPair('code', RelayErrorCode.rateLimited));
    expect(await app.closed, policyCloseCode);
  });

  test('should close a browser that breaks the protocol', () async {
    await use();
    final Peer early = await relay.connect('/app', origin: page);
    early.send(request(1));
    expect(
      await early.next(),
      containsPair('code', RelayErrorCode.invalidFrame),
    );
    final Peer binary = await relay.connect('/app', origin: page);
    binary.sendBinary(<int>[1, 2, 3]);
    expect(await binary.next(), <String, Object?>{
      'type': 'error',
      'code': 'invalid-frame',
      'message': 'text frames only',
    });
    expect(await binary.closed, policyCloseCode);
  });

  test('should tell everybody to come back when it stops', () async {
    await use();
    final TestServer identity = await TestServer.create();
    final Peer agent = await server(identity);
    final Peer app = await browser(identity.fingerprint);
    await relay.stop();
    expect(await agent.closed, 1001);
    expect(await app.closed, 1001);
    await expectLater(relay.connect('/agent'), throwsA(anything));
  });

  test('should forward the address the front end saw', () async {
    await use();
    final TestServer identity = await TestServer.create();
    final Peer agent = await server(identity);
    for (final (String header, String expected) in <(String, String)>[
      ('6.6.6.6, 203.0.113.9', '203.0.113.9'),
      ('203.0.113.7', '203.0.113.7'),
      ('6.6.6.6, not-an-address', '127.0.0.1'),
    ]) {
      final Peer app = await browser(
        identity.fingerprint,
        forwardedFor: header,
      );
      app.send(request(1));
      final Map<String, Object?> forwarded = await agent.next();
      expect(
        (forwarded['headers']! as Map<String, Object?>)['X-Forwarded-For'],
        expected,
        reason: header,
      );
      await app.close();
      expect((await agent.next())['type'], 'close');
    }
  });

  test(
    'should hold 128 servers from one address, React\'s among them',
    () async {
      await use();
      final List<Peer> open = <Peer>[
        for (int index = 0; index < 128; index++)
          await relay.connect(
            index.isEven ? '/agent' : '/react/agent',
            forwardedFor: '198.51.100.1',
          ),
      ];
      for (final String path in <String>['/agent', '/react/agent']) {
        await expectLater(
          relay.connect(path, forwardedFor: '198.51.100.1'),
          refusedWith(503),
        );
      }
      await relay.connect('/agent', forwardedFor: '198.51.100.2');
      await open.first.close();
      await eventually(
        () => relay.connect('/react/agent', forwardedFor: '198.51.100.1'),
      );
    },
  );

  test('should count React\'s pages from one address on their own', () async {
    await use(
      limits: const RelayLimits(maxAppConnectionsPerAddress: 1),
      reactLimits: const RelayLimits(maxAppConnectionsPerAddress: 2),
    );
    const String address = '2001:db8:1:2::1';
    Future<Peer> open(String path, [String from = address]) =>
        relay.connect(path, origin: page, forwardedFor: from);
    final Peer editor = await open('/app');
    final Peer react = await open('/react/app');
    await open('/react/app', '2001:db8:1:2::2');
    for (final String path in <String>['/app', '/react/app']) {
      await expectLater(open(path), refusedWith(503));
    }
    await open('/app', '2001:db8:1:3::1');
    await editor.close();
    await eventually(() => open('/app'));
    await react.close();
    await eventually(() => open('/react/app'));
  });

  test('should name its revision', () async {
    await use(revision: 'gloss-relay-00012-xyz');
    expect(await relay.getText('/revision'), (200, 'gloss-relay-00012-xyz'));
    await use();
    expect((await relay.get('/revision')).$1, 404);
  });

  for (final (String name, List<List<int>> frames)
      in <(String, List<List<int>>)>[
        (
          'a frame header over the limit',
          <List<int>>[_frameHeader(fin: true, opcode: 1, length: 64 << 20)],
        ),
        (
          'fragments that add up past the limit',
          <List<int>>[
            _frame(fin: false, opcode: 1, length: 800),
            _frame(fin: false, opcode: 0, length: 800),
          ],
        ),
      ]) {
    test('should drop a connection that sends $name', () async {
      await use(limits: const RelayLimits(maxFrameBytes: 1024));
      final RawPeer peer = await relay.connectRaw('/agent');
      frames.forEach(peer.add);
      await peer.closed.timeout(const Duration(seconds: 3));
      expect((await relay.get('/healthz')).$1, 200);
    });
  }

  test('should log counts and reasons, never what callers sent', () async {
    final List<String> lines = <String>[];
    final RelayLog log = RelayLog(lines.add);
    await use(log: log);
    final TestServer identity = await TestServer.create();
    final Peer agent = await server(identity);
    final Peer app = await browser(
      identity.fingerprint,
      forwardedFor: '203.0.113.9',
    );
    app.send(request(1));
    await agent.next();
    agent.send(response(1, body: <String, Object?>{'secret': 'payload'}));
    await app.next();
    await expectLater(
      relay.connect('/app', origin: 'https://evil.example'),
      refusedWith(403),
    );
    agent.sendText('{"type":"nonsense","secret":1}');
    expect((await agent.next())['type'], 'error');
    log.report(<String, int>{'servers': 1, 'pages': 1});
    expect(lines, <String>[
      'servers=1 pages=1 refused-origin=1 refused-invalid-frame=1',
    ]);
  });
}

const Map<String, String> _token = <String, String>{
  'Authorization': 'Bearer irs_x',
};

/// A masked client frame header announcing [length] payload bytes.
List<int> _frameHeader({
  required bool fin,
  required int opcode,
  required int length,
}) {
  final BytesBuilder bytes = BytesBuilder()..addByte((fin ? 0x80 : 0) | opcode);
  if (length < 126) {
    bytes.addByte(0x80 | length);
  } else if (length < 65536) {
    bytes
      ..addByte(0x80 | 126)
      ..add(<int>[length >> 8, length & 0xff]);
  } else {
    bytes.addByte(0x80 | 127);
    for (int shift = 56; shift >= 0; shift -= 8) {
      bytes.addByte((length >> shift) & 0xff);
    }
  }
  bytes.add(const <int>[0, 0, 0, 0]);
  return bytes.toBytes();
}

/// A whole masked client frame of [length] times the letter a.
List<int> _frame({
  required bool fin,
  required int opcode,
  required int length,
}) => <int>[
  ..._frameHeader(fin: fin, opcode: opcode, length: length),
  ...List<int>.filled(length, 0x61),
];
