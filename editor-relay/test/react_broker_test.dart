import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'support.dart';

String _statusJson(String serverId, bool online) =>
    '{"type":"status","serverId":"$serverId","online":$online,'
    '"payload":{"online":$online,"requestTimeoutMillis":10000}}';

ReactFrame _route(String requestId, {String method = 'GET', Object? body}) =>
    reactRoute(requestId, serverId: 'S1', method: method, body: body);

ReactFrame _response(String brokerRequestId, String marker) {
  return ReactFrame(
    type: ReactFrameType.data,
    serverId: 'S1',
    requestId: brokerRequestId,
    payload: <String, Object?>{
      'status': 200,
      'body': <String, Object?>{'marker': marker},
    },
  );
}

int _status(ReactFrame frame) => frame.payload!['status'] as int;

ReactFrame _metrics(
  String id,
  String token, {
  String path = '/api/v1/metrics',
}) => ReactFrame(
  type: ReactFrameType.route,
  serverId: 'S1',
  requestId: id,
  payload: <String, Object?>{
    'method': 'GET',
    'path': path,
    'headers': <String, Object?>{'Authorization': 'Bearer $token'},
  },
);

void main() {
  test(
    'coalesces only matching authorization and survives first waiter removal',
    () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink first = ReactFakeSink();
      final ReactFakeSink second = ReactFakeSink();
      final ReactFakeSink otherToken = ReactFakeSink();
      broker.registerServer('S1', agent);
      for (final ReactFakeSink app in <ReactFakeSink>[
        first,
        second,
        otherToken,
      ]) {
        broker.subscribeApp('S1', app);
      }
      broker.routeFromApp('S1', first, _metrics('first', 'token-a'));
      broker.routeFromApp('S1', second, _metrics('second', 'token-a'));
      broker.routeFromApp('S1', otherToken, _metrics('other', 'token-b'));
      expect(agent.sent, hasLength(2));
      expect(broker.pendingCount, 3);
      broker.unregisterApp(first);
      broker.routeFromServer(
        'S1',
        agent,
        _response(agent.sent.first.requestId!, 'snapshot'),
      );
      expect(first.replies, isEmpty);
      expect(second.replies.single.requestId, 'second');
      expect(otherToken.replies, isEmpty);
      broker.unregisterServer('S1', agent);
      expect(_status(otherToken.replies.single), 503);
      expect(broker.pendingCount, 0);
      broker.registerServer('S1', agent);
      broker.routeFromApp('S1', second, _metrics('next', 'token-a'));
      expect(agent.sent, hasLength(3));
      broker.unregisterApp(second);
    },
  );

  group('ReactBroker', () {
    test('rewrites broker request ID and restores the browser request ID', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);

      expect(broker.routeFromApp('S1', app, _route('client-1')), isTrue);
      expect(agent.sent, hasLength(1));
      final String brokerRequestId = agent.sent.single.requestId!;
      expect(brokerRequestId, isNot('client-1'));
      expect(broker.pendingCount, 1);

      expect(
        broker.routeFromServer('S1', agent, _response(brokerRequestId, 'one')),
        isTrue,
      );

      expect(app.replies, hasLength(1));
      expect(app.replies.single.requestId, 'client-1');
      expect(app.replies.single.payload!['body'], <String, Object?>{
        'marker': 'one',
      });
      expect(broker.pendingCount, 0);
    });

    test('isolates two apps that use the same client request ID', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink appA = ReactFakeSink();
      final ReactFakeSink appB = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', appA);
      broker.subscribeApp('S1', appB);

      expect(broker.routeFromApp('S1', appA, _route('same-id')), isTrue);
      expect(broker.routeFromApp('S1', appB, _route('same-id')), isTrue);
      expect(agent.sent, hasLength(2));
      final String brokerIdA = agent.sent[0].requestId!;
      final String brokerIdB = agent.sent[1].requestId!;
      expect(brokerIdA, isNot(brokerIdB));
      expect(brokerIdA, isNot('same-id'));
      expect(brokerIdB, isNot('same-id'));

      broker.routeFromServer('S1', agent, _response(brokerIdB, 'B'));
      expect(appA.replies, isEmpty);
      expect(appB.replies, hasLength(1));
      expect(appB.replies.single.requestId, 'same-id');
      expect(appB.replies.single.payload!['body'], <String, Object?>{
        'marker': 'B',
      });

      broker.routeFromServer('S1', agent, _response(brokerIdA, 'A'));
      expect(appA.replies, hasLength(1));
      expect(appA.replies.single.requestId, 'same-id');
      expect(appA.replies.single.payload!['body'], <String, Object?>{
        'marker': 'A',
      });
      expect(appB.replies, hasLength(1));
    });

    test('drops unknown and already completed broker response IDs', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);

      expect(
        broker.routeFromServer('S1', agent, _response('unknown', 'bad')),
        isFalse,
      );
      expect(app.replies, isEmpty);

      broker.routeFromApp('S1', app, _route('client-1'));
      final String brokerRequestId = agent.sent.single.requestId!;
      expect(
        broker.routeFromServer(
          'S1',
          agent,
          _response(brokerRequestId, 'first'),
        ),
        isTrue,
      );
      expect(
        broker.routeFromServer(
          'S1',
          agent,
          _response(brokerRequestId, 'second'),
        ),
        isFalse,
      );
      expect(app.replies, hasLength(1));
    });

    test('rejects a response from a replaced agent connection', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink oldAgent = ReactFakeSink();
      final ReactFakeSink newAgent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', oldAgent);
      broker.subscribeApp('S1', app);
      broker.routeFromApp('S1', app, _route('client-1'));
      final String brokerRequestId = oldAgent.sent.single.requestId!;

      broker.registerServer('S1', newAgent);
      expect(oldAgent.closed, isTrue);
      expect(app.replies, hasLength(1));
      expect(_status(app.replies.single), 503);
      expect(
        broker.routeFromServer(
          'S1',
          oldAgent,
          _response(brokerRequestId, 'late'),
        ),
        isFalse,
      );
      expect(app.replies, hasLength(1));
    });

    test('removes every pending request when an app disconnects', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);
      broker.routeFromApp('S1', app, _route('one'));
      broker.routeFromApp('S1', app, _route('two'));
      expect(broker.pendingCount, 2);

      broker.unregisterApp(app);

      expect(broker.pendingCount, 0);
      expect(broker.appCount, 0);
      for (final ReactFrame routed in agent.sent) {
        expect(
          broker.routeFromServer(
            'S1',
            agent,
            _response(routed.requestId!, 'late'),
          ),
          isFalse,
        );
      }
      expect(app.replies, isEmpty);
    });

    test('fails pending requests when the agent disconnects', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);
      broker.routeFromApp('S1', app, _route('client-1'));

      broker.unregisterServer('S1', agent);

      expect(broker.pendingCount, 0);
      expect(app.replies, hasLength(1));
      expect(app.replies.single.requestId, 'client-1');
      expect(_status(app.replies.single), 503);
    });

    test('enforces the per-app pending request limit', () {
      const RelayLimits limits = RelayLimits(
        maxPendingPerApp: 1,
        maxPendingGlobal: 2,
      );
      final ReactBroker broker = ReactBroker(limits: limits);
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);

      expect(broker.routeFromApp('S1', app, _route('one')), isTrue);
      expect(broker.routeFromApp('S1', app, _route('two')), isFalse);

      expect(agent.sent, hasLength(1));
      expect(app.replies, hasLength(1));
      expect(app.replies.single.requestId, 'two');
      expect(_status(app.replies.single), 429);
      broker.unregisterApp(app);
    });

    test('enforces the global pending request limit across apps', () {
      const RelayLimits limits = RelayLimits(
        maxPendingPerApp: 1,
        maxPendingGlobal: 1,
      );
      final ReactBroker broker = ReactBroker(limits: limits);
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink appA = ReactFakeSink();
      final ReactFakeSink appB = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', appA);
      broker.subscribeApp('S1', appB);

      expect(broker.routeFromApp('S1', appA, _route('one')), isTrue);
      expect(broker.routeFromApp('S1', appB, _route('two')), isFalse);

      expect(agent.sent, hasLength(1));
      expect(appA.replies, isEmpty);
      expect(appB.replies, hasLength(1));
      expect(_status(appB.replies.single), 503);
      broker.unregisterApp(appA);
      broker.unregisterApp(appB);
    });

    test('rejects duplicate pending IDs within one app connection', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);

      expect(broker.routeFromApp('S1', app, _route('same')), isTrue);
      expect(broker.routeFromApp('S1', app, _route('same')), isFalse);

      expect(agent.sent, hasLength(1));
      expect(app.replies, hasLength(1));
      expect(_status(app.replies.single), 409);
      broker.unregisterApp(app);
    });

    test(
      'expires pending requests and restores the browser request ID',
      () async {
        const RelayLimits limits = RelayLimits(
          requestTimeout: Duration(milliseconds: 20),
        );
        final ReactBroker broker = ReactBroker(limits: limits);
        final ReactFakeSink agent = ReactFakeSink();
        final ReactFakeSink app = ReactFakeSink();
        broker.registerServer('S1', agent);
        broker.subscribeApp('S1', app);
        broker.routeFromApp('S1', app, _route('client-timeout'));

        await Future<void>.delayed(const Duration(milliseconds: 60));

        expect(broker.pendingCount, 0);
        expect(app.replies, hasLength(1));
        expect(app.replies.single.requestId, 'client-timeout');
        expect(_status(app.replies.single), 504);
      },
    );

    test('requires mutating bodies to be pre-encoded JSON strings', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);

      expect(
        broker.routeFromApp(
          'S1',
          app,
          _route('bad-body', method: 'PUT', body: <String, Object?>{'x': 1}),
        ),
        isFalse,
      );

      expect(agent.sent, isEmpty);
      expect(_status(app.replies.single), 400);
      final Map<String, Object?> responseBody =
          app.replies.single.payload!['body'] as Map<String, Object?>;
      final Map<String, Object?> error =
          responseBody['error'] as Map<String, Object?>;
      expect(error['message'], contains('JSON-encoded string'));
    });

    test('preserves an encoded mutating request body exactly', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', app);
      const String body = '{"enabled":true}';

      expect(
        broker.routeFromApp(
          'S1',
          app,
          _route('put', method: 'PUT', body: body),
        ),
        isTrue,
      );

      expect(agent.sent.single.payload!['body'], body);
      broker.unregisterApp(app);
    });

    test('offline subscription and request return scoped errors', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink app = ReactFakeSink();
      broker.subscribeApp('S1', app);
      expect(app.replies, hasLength(1));
      expect(app.replies.first.type, ReactFrameType.error);

      expect(broker.routeFromApp('S1', app, _route('offline')), isFalse);

      expect(app.replies, hasLength(2));
      expect(app.replies.last.requestId, 'offline');
      expect(_status(app.replies.last), 503);
    });

    test('broadcasts offline then online status across an agent reconnect', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final ReactFakeSink appA = ReactFakeSink();
      final ReactFakeSink appB = ReactFakeSink();
      final ReactFakeSink otherServer = ReactFakeSink();
      broker.registerServer('S1', agent);
      broker.subscribeApp('S1', appA);
      broker.subscribeApp('S1', appB);
      broker.subscribeApp('S2', otherServer);

      broker.unregisterServer('S1', agent);
      broker.unregisterServer('S1', agent);
      broker.registerServer('S1', ReactFakeSink());

      expect(appA.statuses, <bool>[true, false, true]);
      expect(appB.statuses, <bool>[true, false, true]);
      expect(appA.sent[1].encode(), _statusJson('S1', false));
      expect(appA.sent[2].encode(), _statusJson('S1', true));
      expect(otherServer.statuses, <bool>[false]);
    });

    test('subscribe while offline sends status before the offline error', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink app = ReactFakeSink();
      broker.subscribeApp('S1', app);

      expect(app.sent, hasLength(2));
      expect(app.sent[0].encode(), _statusJson('S1', false));
      expect(app.sent[1].type, ReactFrameType.error);
      expect(app.sent[1].payload!['message'], 'server offline');
    });

    test('subscribe while online sends only an online status', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', ReactFakeSink());
      broker.subscribeApp('S1', app);

      expect(app.sent.single.encode(), _statusJson('S1', true));
    });

    test('a replaced registration sends one online status and no offline', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink oldAgent = ReactFakeSink();
      final ReactFakeSink newAgent = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      broker.registerServer('S1', oldAgent);
      broker.subscribeApp('S1', app);

      broker.registerServer('S1', newAgent);
      broker.unregisterServer('S1', oldAgent);

      expect(app.statuses, <bool>[true, true]);
      expect(broker.isOnline('S1'), isTrue);
    });

    test('coalesces compact and full metrics polls separately', () {
      const String compactPath = '/api/v1/metrics?compact=1';
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agent = ReactFakeSink();
      final List<ReactFakeSink> full = <ReactFakeSink>[
        ReactFakeSink(),
        ReactFakeSink(),
      ];
      final List<ReactFakeSink> compact = <ReactFakeSink>[
        ReactFakeSink(),
        ReactFakeSink(),
      ];
      broker.registerServer('S1', agent);
      for (final ReactFakeSink app in <ReactFakeSink>[...full, ...compact]) {
        broker.subscribeApp('S1', app);
      }
      for (final ReactFakeSink app in full) {
        broker.routeFromApp('S1', app, _metrics('full', 'token-a'));
      }
      for (final ReactFakeSink app in compact) {
        broker.routeFromApp(
          'S1',
          app,
          _metrics('compact', 'token-a', path: compactPath),
        );
      }

      expect(agent.sent, hasLength(2));
      final ReactFrame compactRoute = agent.sent.singleWhere(
        (ReactFrame frame) => frame.payload!['path'] == compactPath,
      );
      final ReactFrame fullRoute = agent.sent.singleWhere(
        (ReactFrame frame) => frame.payload!['path'] == '/api/v1/metrics',
      );

      broker.routeFromServer(
        'S1',
        agent,
        _response(compactRoute.requestId!, 'compact-body'),
      );
      for (final ReactFakeSink app in compact) {
        expect(app.replies.single.requestId, 'compact');
        expect(app.replies.single.payload!['body'], <String, Object?>{
          'marker': 'compact-body',
        });
      }
      for (final ReactFakeSink app in full) {
        expect(app.replies, isEmpty);
      }

      broker.routeFromServer(
        'S1',
        agent,
        _response(fullRoute.requestId!, 'full-body'),
      );
      for (final ReactFakeSink app in full) {
        expect(app.replies.single.payload!['body'], <String, Object?>{
          'marker': 'full-body',
        });
      }
      expect(broker.pendingCount, 0);
    });

    test('online and session counts reflect registrations', () {
      final ReactBroker broker = ReactBroker();
      final ReactFakeSink agentA = ReactFakeSink();
      final ReactFakeSink agentB = ReactFakeSink();
      final ReactFakeSink app = ReactFakeSink();
      expect(broker.onlineCount, 0);
      expect(broker.appCount, 0);

      broker.registerServer('A', agentA);
      broker.registerServer('B', agentB);
      broker.subscribeApp('A', app);

      expect(broker.onlineCount, 2);
      expect(broker.appCount, 1);
      broker.unregisterServer('A', agentA);
      broker.unregisterApp(app);
      expect(broker.onlineCount, 1);
      expect(broker.appCount, 0);
    });
  });
}
