import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:editor_relay/editor_relay.dart';
import 'package:fake_async/fake_async.dart';
import 'package:test/test.dart';

import 'editor_cases.dart';
import 'memory_socket.dart';
import 'react_cases.dart';
import 'relay_harness.dart';
import 'support.dart';

const String _own = 'gloss-relay-00011-abc';
const String _next = 'gloss-relay-00012-xyz';

/// A relay whose service moves to another revision.
void main() {
  test('should send its connections over, spread, and take no new ones', () {
    fakeAsync((FakeAsync clock) {
      T now<T>(Future<T> future) {
        late T value;
        unawaited(future.then((T result) => value = result));
        clock.flushMicrotasks();
        return value;
      }

      const RelayLimits patient = RelayLimits(
        handshakeTimeout: Duration(minutes: 30),
        subscriptionTimeout: Duration(minutes: 30),
        pingInterval: Duration(hours: 1),
      );
      final List<String> lines = <String>[];
      final RelayService service = RelayService(
        log: RelayLog(lines.add),
        limits: patient,
        reactLimits: patient,
        revision: _own,
      );
      final MemoryHarness relay = MemoryHarness(service);
      String answer = _own;
      service.watchRevision(() async => answer);

      final Map<int, (Duration, int?)> closed = <int, (Duration, int?)>{};
      for (int index = 0; index < 10; index++) {
        final Peer peer = now(
          index.isEven
              ? relay.connect('/agent')
              : relay.connect('/react/app', origin: reactPage),
        );
        unawaited(
          peer.ended.then((int? code) => closed[index] = (clock.elapsed, code)),
        );
      }
      clock.elapse(const Duration(minutes: 1));
      answer = _next;
      clock.elapse(const Duration(seconds: 44));
      expect(closed, isEmpty);
      expect(now(relay.connect('/agent').then((Peer _) => 101)), 101);

      clock.elapse(const Duration(seconds: 1));
      expect(
        now(
          relay
              .connect('/agent')
              .then(
                (Peer _) => 101,
                onError: (Object refusal) => (refusal as RefusedUpgrade).status,
              ),
        ),
        503,
      );
      expect(now(relay.getText('/revision')), (200, _own));
      clock.elapse(const Duration(seconds: 5));
      expect(closed, <int, (Duration, int?)>{
        for (int index = 0; index < 10; index++)
          index: (
            const Duration(seconds: 105) +
                const Duration(seconds: 5) * (index / 11),
            index.isEven ? 1001 : 4012,
          ),
      });

      clock.elapse(const Duration(minutes: 5));
      expect(closed, hasLength(10));
      answer = _own;
      clock.elapse(const Duration(seconds: 15));
      expect(now(relay.connect('/agent').then((Peer _) => 101)), 101);
      expect(lines, <String>[
        'editor-relay replaced, closing 11 connections',
        'editor-relay in service again',
      ]);
      unawaited(service.close());
      clock.elapse(const Duration(seconds: 5));
    });
  });

  test('should say goodbye to servers and pages as on a stop', () async {
    final RelayService service = RelayService(
      log: RelayLog((String _) {}),
      revision: _own,
    );
    final MemoryHarness relay = MemoryHarness(service);
    addTearDown(relay.stop);
    final TestServer identity = await TestServer.create();
    final Peer agent = await relay.connect('/agent');
    await agent.register(identity);
    final Peer app = await relay.connect('/app', origin: page);
    app.send(subscribe(identity.fingerprint));
    await app.next();
    final Peer reactAgent = await relay.connect('/react/agent');
    await reactAgent.registerReact(identity);
    service.handOver(over: const Duration(milliseconds: 40));
    expect(await agent.closed, 1001);
    expect(await app.closed, 1001);
    expect(await reactAgent.closed, 4012);
  });

  group('askRevision', () {
    Future<String?> ask(
      FutureOr<void> Function(HttpRequest) answer, {
      Duration timeout = const Duration(seconds: 5),
    }) async {
      final MemoryServerSocket listener = MemoryServerSocket();
      final HttpServer server = HttpServer.listenOn(listener)..listen(answer);
      addTearDown(() => server.close(force: true));
      final HttpClient client = HttpClient()
        ..connectionFactory = (Uri url, String? host, int? port) async =>
            ConnectionTask.fromSocket<Socket>(listener.dial(), () {});
      return HttpOverrides.runZoned(
        () => askRevision(
          Uri.parse('https://relay.example.run.app'),
          timeout: timeout,
        ),
        createHttpClient: (SecurityContext? _) => client,
      );
    }

    Future<void> reply(HttpRequest request, int status, String body) {
      request.response
        ..statusCode = status
        ..write(body);
      return request.response.close();
    }

    test('should read the name another relay gives', () async {
      for (final String? revision in <String?>[_next, null]) {
        final HttpHarness other =
            await HttpHarness.inMemory(revision: revision) as HttpHarness;
        addTearDown(other.stop);
        expect(
          await HttpOverrides.runZoned(
            () => askRevision(Uri.parse('https://relay.example.run.app')),
            createHttpClient: (SecurityContext? _) => other.client,
          ),
          revision,
        );
      }
    });

    test('should take nothing else for a name', () async {
      for (final (int status, String body) in <(int, String)>[
        (404, jsonEncode(<String, String>{'error': 'not found'})),
        (503, _next),
        (302, _next),
        (200, ''),
        (200, '<html><body>Error</body></html>'),
        (200, 'x' * 100000),
      ]) {
        expect(
          await ask((HttpRequest request) {
            if (status == 302) request.response.headers.set('location', '/x');
            return reply(request, status, body);
          }),
          isNull,
          reason: '$status',
        );
      }
    });

    test('should give up on an answer that does not come', () async {
      await expectLater(
        ask((HttpRequest _) {}, timeout: const Duration(milliseconds: 30)),
        throwsA(isA<TimeoutException>()),
      );
    });
  });
}
