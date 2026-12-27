import 'dart:async';
import 'dart:collection';
import 'dart:convert';
import 'dart:math';

import 'package:editor_relay/src/react/react_frame.dart';
import 'package:editor_relay/src/react/react_sink.dart';
import 'package:editor_relay/src/relay_address.dart';
import 'package:editor_relay/src/relay_limits.dart';

const Set<String> _coalescedMetricsPaths = <String>{
  '/api/v1/metrics',
  '/api/v1/metrics?compact=1',
};

/// Routes only the server answers for a valid token, asked by every page right
/// after it connects, also through a network's proxy. Anything not listed
/// proves nothing: `/api/v1/ping` and `/api/v1/pair` answer everybody.
final RegExp _signedInPath = RegExp(
  r'^/api/v1/(network/servers/[^/]+/api/v1/)?(identity|metrics|whoami)$',
);

/// Routes React's frames between pages and servers. Everything is in memory.
///
/// Each request gets an id of the relay's own on its server connection. The
/// answer goes only to the page that asked, with the page's id restored.
final class ReactBroker {
  final RelayLimits limits;
  final Map<String, ReactSink> _servers = <String, ReactSink>{};
  final HashMap<ReactSink, _App> _apps = HashMap<ReactSink, _App>.identity();
  final Map<String, Set<_App>> _appsByServer = <String, Set<_App>>{};
  final Map<String, _PendingRequest> _pending = <String, _PendingRequest>{};
  final Map<String, _MetricsRequest> _metricsByKey =
      <String, _MetricsRequest>{};
  final Map<String, _MetricsRequest> _metricsByRequest =
      <String, _MetricsRequest>{};
  final String _requestPrefix;
  int _nextRequestId = 0;

  ReactBroker({this.limits = RelayLimits.react, Random? random})
    : _requestPrefix = _randomToken(random ?? Random.secure()) {
    limits.validate();
  }

  /// Registers [agent] as the server [serverId], replacing an earlier
  /// connection with the same key. Returns false at the server limit.
  bool registerServer(String serverId, ReactSink agent) {
    final ReactSink? existing = _servers[serverId];
    if (identical(existing, agent)) return true;
    if (existing == null && _servers.length >= limits.maxAgents) return false;
    if (existing != null) {
      _failPendingForServer(serverId, 'server connection was replaced');
    }
    _servers[serverId] = agent;
    existing?.closeWithError('replaced by new registration');
    _broadcastStatus(serverId, true);
    return true;
  }

  void unregisterServer(String serverId, ReactSink agent) {
    if (!identical(_servers[serverId], agent)) return;
    _servers.remove(serverId);
    _failPendingForServer(serverId, 'server disconnected');
    _broadcastStatus(serverId, false);
  }

  /// Subscribes the page [app] from [address] to [serverId]. Returns null, or
  /// why the connection is refused.
  String? subscribeApp(String serverId, ReactSink app, {String? address}) {
    final Set<_App> subscribers = _appsByServer[serverId] ?? <_App>{};
    final String? group = address == null ? null : addressKey(address);
    if (_apps.length >= limits.maxApps || !limits.admits(subscribers, group)) {
      return 'too many connections to this server';
    }
    final _App registration = _App(app, serverId, group);
    _apps[app] = registration;
    _appsByServer[serverId] = subscribers..add(registration);
    final bool online = _servers.containsKey(serverId);
    app.send(_statusFrame(serverId, online));
    if (!online) {
      app.send(
        ReactFrame(
          type: ReactFrameType.error,
          serverId: serverId,
          payload: <String, Object?>{
            'code': 'server_offline',
            'message': 'server offline',
          },
        ),
      );
    }
    return null;
  }

  /// True once the server answered the page [app] a route that needs a token.
  bool isSignedIn(ReactSink app) => _apps[app]?.signedIn ?? false;

  /// Drops the page [app] and its waiting requests.
  void unregisterApp(ReactSink app) {
    final _App? registration = _apps.remove(app);
    if (registration == null) return;
    final Set<_App>? subscribers = _appsByServer[registration.serverId];
    subscribers?.remove(registration);
    if (subscribers != null && subscribers.isEmpty) {
      _appsByServer.remove(registration.serverId);
    }
    for (final String brokerRequestId in List<String>.of(
      registration.pendingByClientId.values,
    )) {
      _takePending(brokerRequestId);
    }
  }

  void rejectRateLimited(String serverId, ReactSink app, String requestId) {
    _sendFailure(
      app,
      serverId,
      requestId,
      429,
      'relay_rate_limited',
      'relay rate limit exceeded',
    );
  }

  bool routeFromApp(String serverId, ReactSink app, ReactFrame frame) {
    final String? clientRequestId = frame.requestId;
    final _App? registration = _apps[app];
    if (registration == null || registration.serverId != serverId) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        400,
        'bad_request',
        'app is not subscribed to this server',
      );
      return false;
    }
    if (frame.type != ReactFrameType.route || clientRequestId == null) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        400,
        'bad_request',
        'route frame requires a requestId',
      );
      return false;
    }
    final String? payloadError = _validateRoutePayload(frame.payload);
    if (payloadError != null) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        400,
        'bad_request',
        payloadError,
      );
      return false;
    }
    if (registration.pendingByClientId.containsKey(clientRequestId)) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        409,
        'conflict',
        'requestId is already pending',
      );
      return false;
    }
    if (registration.pendingByClientId.length >= limits.maxPendingPerApp) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        429,
        'relay_rate_limited',
        'too many pending requests for this app connection',
      );
      return false;
    }
    if (_pending.length >= limits.maxPendingGlobal) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        503,
        'relay_busy',
        'relay pending request capacity reached',
      );
      return false;
    }
    final ReactSink? agent = _servers[serverId];
    if (agent == null) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        503,
        'server_offline',
        'server offline',
      );
      return false;
    }
    if (agent.queuedBytes >= limits.maxQueuedBytes) {
      _sendFailure(
        app,
        serverId,
        clientRequestId,
        503,
        'relay_busy',
        'server connection is too slow',
      );
      return false;
    }

    final String? metricsKey = _metricsKey(serverId, frame.payload!);
    final _MetricsRequest? shared = metricsKey == null
        ? null
        : _metricsByKey[metricsKey];
    final String brokerRequestId = _newBrokerRequestId();
    final _PendingRequest pending = _PendingRequest(
      app: app,
      serverId: serverId,
      clientRequestId: clientRequestId,
      needsToken: _needsToken(frame.payload!),
      metrics: shared,
    );
    pending.timeout = Timer(
      limits.requestTimeout,
      () => _expireRequest(brokerRequestId),
    );
    _pending[brokerRequestId] = pending;
    registration.pendingByClientId[clientRequestId] = brokerRequestId;

    if (shared != null) {
      shared.waiters.add(brokerRequestId);
      return true;
    }
    if (metricsKey != null) {
      final _MetricsRequest group = _MetricsRequest(
        metricsKey,
        serverId,
        brokerRequestId,
      );
      group.waiters.add(brokerRequestId);
      pending.metrics = group;
      _metricsByKey[metricsKey] = group;
      _metricsByRequest[brokerRequestId] = group;
    }

    agent.send(
      ReactFrame(
        type: ReactFrameType.route,
        serverId: serverId,
        requestId: brokerRequestId,
        payload: frame.payload,
      ),
    );
    return true;
  }

  bool routeFromServer(String serverId, ReactSink agent, ReactFrame frame) {
    if (!identical(_servers[serverId], agent)) return false;
    if (frame.type != ReactFrameType.data &&
        frame.type != ReactFrameType.error) {
      return false;
    }
    final String? brokerRequestId = frame.requestId;
    if (brokerRequestId == null) return false;
    final _MetricsRequest? shared = _metricsByRequest[brokerRequestId];
    final _PendingRequest? pending = _pending[brokerRequestId];
    if (shared == null && (pending == null || pending.serverId != serverId)) {
      return false;
    }
    if (shared != null && shared.serverId != serverId) return false;

    final String? responseError = _validateResponse(frame);
    final List<String> waiters = shared == null
        ? <String>[brokerRequestId]
        : List<String>.of(shared.waiters);
    for (final String waiter in waiters) {
      final _PendingRequest? completed = _takePending(waiter);
      if (completed == null) continue;
      if (responseError != null) {
        _sendFailure(
          completed.app,
          serverId,
          completed.clientRequestId,
          502,
          'bad_gateway',
          responseError,
        );
      } else {
        final Object? status = frame.payload!['status'];
        if (completed.needsToken &&
            status is int &&
            status >= 200 &&
            status < 300) {
          _apps[completed.app]?.signedIn = true;
        }
        completed.app.send(
          ReactFrame(
            type: frame.type,
            serverId: serverId,
            requestId: completed.clientRequestId,
            payload: frame.payload,
          ),
        );
      }
    }
    return responseError == null;
  }

  String? _metricsKey(String serverId, Map<String, Object?> payload) {
    final Object? path = payload['path'];
    if (payload['method'] != 'GET' ||
        !_coalescedMetricsPaths.contains(path) ||
        (payload['body'] != null && payload['body'] != '')) {
      return null;
    }
    if (!_hasToken(payload)) return null;
    final Map<String, Object?> headers =
        payload['headers']! as Map<String, Object?>;
    final List<String> names = headers.keys.toList()..sort();
    return jsonEncode(<Object?>[
      serverId,
      path,
      for (final String name in names) <Object?>[name, headers[name]],
    ]);
  }

  static bool _hasToken(Map<String, Object?> payload) {
    final Map<String, Object?> headers =
        payload['headers']! as Map<String, Object?>;
    final Object? authorization =
        headers['Authorization'] ?? headers['authorization'];
    return authorization is String &&
        authorization.startsWith('Bearer ') &&
        authorization.length > 7;
  }

  static bool _needsToken(Map<String, Object?> payload) =>
      _hasToken(payload) &&
      _signedInPath.hasMatch((payload['path']! as String).split('?').first);

  bool isOnline(String serverId) => _servers.containsKey(serverId);

  int get onlineCount => _servers.length;

  int get appCount => _apps.length;

  int get pendingCount => _pending.length;

  void _broadcastStatus(String serverId, bool online) {
    final Set<_App>? subscribers = _appsByServer[serverId];
    if (subscribers == null) return;
    final ReactFrame frame = _statusFrame(serverId, online);
    for (final _App app in List<_App>.of(subscribers)) {
      app.sink.send(frame);
    }
  }

  ReactFrame _statusFrame(String serverId, bool online) => ReactFrame(
    type: ReactFrameType.status,
    serverId: serverId,
    online: online,
    payload: <String, Object?>{
      'online': online,
      'requestTimeoutMillis': limits.requestTimeout.inMilliseconds,
    },
  );

  void _failPendingForServer(String serverId, String message) {
    final List<String> brokerRequestIds = <String>[
      for (final MapEntry<String, _PendingRequest> entry in _pending.entries)
        if (entry.value.serverId == serverId) entry.key,
    ];
    for (final String brokerRequestId in brokerRequestIds) {
      final _PendingRequest? pending = _takePending(brokerRequestId);
      if (pending != null) {
        _sendFailure(
          pending.app,
          pending.serverId,
          pending.clientRequestId,
          503,
          'server_offline',
          message,
        );
      }
    }
  }

  void _expireRequest(String brokerRequestId) {
    final _PendingRequest? pending = _takePending(brokerRequestId);
    if (pending == null) return;
    _sendFailure(
      pending.app,
      pending.serverId,
      pending.clientRequestId,
      504,
      'relay_timeout',
      'relay request timed out',
    );
  }

  _PendingRequest? _takePending(String brokerRequestId) {
    final _PendingRequest? pending = _pending.remove(brokerRequestId);
    if (pending == null) return null;
    pending.timeout?.cancel();
    final _MetricsRequest? group = pending.metrics;
    if (group != null) {
      group.waiters.remove(brokerRequestId);
      if (group.waiters.isEmpty) {
        _metricsByKey.remove(group.key);
        _metricsByRequest.remove(group.requestId);
      }
    }
    _apps[pending.app]?.pendingByClientId.remove(pending.clientRequestId);
    return pending;
  }

  /// A refused route: `{"error": {"code", "message"}}` with [status], the
  /// shape the server's own refusals have.
  void _sendFailure(
    ReactSink app,
    String serverId,
    String? requestId,
    int status,
    String code,
    String message,
  ) {
    if (requestId == null) {
      app.send(
        ReactFrame(
          type: ReactFrameType.error,
          serverId: serverId,
          payload: <String, Object?>{'code': code, 'message': message},
        ),
      );
      return;
    }
    app.send(
      ReactFrame(
        type: ReactFrameType.data,
        serverId: serverId,
        requestId: requestId,
        payload: <String, Object?>{
          'status': status,
          'body': <String, Object?>{
            'error': <String, Object?>{'code': code, 'message': message},
          },
        },
      ),
    );
  }

  String _newBrokerRequestId() {
    final int requestNumber = _nextRequestId++;
    return '$_requestPrefix-${requestNumber.toRadixString(36)}';
  }

  static String _randomToken(Random random) {
    final List<int> bytes = List<int>.generate(
      18,
      (int index) => random.nextInt(256),
      growable: false,
    );
    return base64Url.encode(bytes).replaceAll('=', '');
  }

  static String? _validateRoutePayload(Map<String, Object?>? payload) {
    if (payload == null) return 'route frame requires a payload';
    if (payload.keys.any(
      (String key) =>
          !const <String>{'method', 'path', 'headers', 'body'}.contains(key),
    )) {
      return 'route payload contains an unknown field';
    }
    final Object? methodRaw = payload['method'];
    final Object? pathRaw = payload['path'];
    final Object? headersRaw = payload['headers'];
    if (methodRaw is! String ||
        !const <String>{
          'GET',
          'POST',
          'PUT',
          'PATCH',
          'DELETE',
        }.contains(methodRaw.toUpperCase())) {
      return 'route method is invalid';
    }
    if (pathRaw is! String ||
        !pathRaw.startsWith('/api/v1/') ||
        pathRaw.length > 2048 ||
        pathRaw.contains('\\')) {
      return 'route path is invalid';
    }
    if (headersRaw is! Map<String, Object?> ||
        headersRaw.keys.any((String key) => key.length > 256) ||
        headersRaw.values.any(
          (Object? value) => value is! String || value.length > 8192,
        )) {
      return 'route headers must contain bounded string values';
    }
    final Object? body = payload['body'];
    if (body != null && body is! String) {
      return 'route body must be a JSON-encoded string';
    }
    final String method = methodRaw.toUpperCase();
    if ((method == 'GET' || method == 'DELETE') &&
        body is String &&
        body.isNotEmpty) {
      return '$method requests do not carry a body in the React relay contract';
    }
    return null;
  }

  static String? _validateResponse(ReactFrame frame) {
    final Map<String, Object?>? payload = frame.payload;
    if (payload == null) return 'server returned an empty response payload';
    if (frame.type == ReactFrameType.error) {
      return payload['message'] is String
          ? null
          : 'server returned a malformed error payload';
    }
    final Object? status = payload['status'];
    final Object? body = payload['body'];
    if (status is! int || status < 100 || status > 599) {
      return 'server returned an invalid HTTP status';
    }
    if (body is! Map<String, Object?>) {
      return 'server returned a non-object response body';
    }
    return null;
  }
}

final class _App implements Subscriber {
  final ReactSink sink;
  final String serverId;
  @override
  final String? group;
  @override
  bool signedIn = false;
  final Map<String, String> pendingByClientId = <String, String>{};

  _App(this.sink, this.serverId, this.group);
}

final class _PendingRequest {
  final ReactSink app;
  final String serverId;
  final String clientRequestId;

  /// A 2xx answer means the server took the page's token.
  final bool needsToken;
  Timer? timeout;
  _MetricsRequest? metrics;

  _PendingRequest({
    required this.app,
    required this.serverId,
    required this.clientRequestId,
    required this.needsToken,
    this.metrics,
  });
}

final class _MetricsRequest {
  final String key;
  final String serverId;
  final String requestId;
  final Set<String> waiters = <String>{};

  _MetricsRequest(this.key, this.serverId, this.requestId);
}
