import 'dart:async';

import 'package:editor_relay/src/frame_guard.dart';
import 'package:editor_relay/src/react/react_broker.dart';
import 'package:editor_relay/src/react/react_frame.dart';
import 'package:editor_relay/src/react/react_identity.dart';
import 'package:editor_relay/src/react/react_sink.dart';
import 'package:editor_relay/src/socket_session.dart';

final RegExp _serverIdPattern = RegExp(r'^[0-9a-f]{64}$');

/// What both ends of React's protocol share: frame checks, rate and the end.
abstract base class _ReactSession implements SocketSession {
  final ReactBroker _broker;
  final ReactSink _sink;
  final MessageRateLimiter _rate;
  bool _closed = false;

  _ReactSession(this._broker, this._sink, int maximumPerWindow)
    : _rate = MessageRateLimiter(
        maximumPerWindow,
        _broker.limits.messageRateWindow,
      );

  Future<void>? _onFrame(ReactFrame frame);

  void _onOverRate(ReactFrame frame);

  void _release();

  @override
  Future<void>? onText(String text) {
    if (_closed) return null;
    if (utf8Length(text) > _broker.limits.maxFrameBytes) {
      _fail('frame size limit exceeded');
      return null;
    }
    final ReactFrame? frame = ReactFrame.decode(text);
    if (frame == null) {
      _fail('malformed relay frame');
      return null;
    }
    if (_rate.allow()) return _onFrame(frame);
    _onOverRate(frame);
    return null;
  }

  @override
  void onBinary() => _fail('binary frames are not supported');

  @override
  void onDone() {
    if (_closed) return;
    _closed = true;
    _release();
  }

  void _fail(String message) {
    if (_closed) return;
    onDone();
    _sink.closeWithError(message);
  }
}

/// One `/react/agent` connection: challenge, signed registration, then the
/// answers to its requests.
final class ReactAgentSession extends _ReactSession {
  final ReactVerifier _verifier;
  final String _nonce;
  late final Timer _handshakeTimer;
  bool _answered = false;
  String? _serverId;

  ReactAgentSession({
    required ReactBroker broker,
    required ReactVerifier verifier,
    required ReactSink sink,
  }) : _verifier = verifier,
       _nonce = verifier.issueNonce(),
       super(broker, sink, broker.limits.maxAgentMessagesPerWindow) {
    _handshakeTimer = Timer(
      broker.limits.handshakeTimeout,
      () => _fail('agent handshake timed out'),
    );
    _sink.send(
      ReactFrame(
        type: ReactFrameType.challenge,
        payload: <String, Object?>{'nonce': _nonce},
      ),
    );
  }

  @override
  void _onOverRate(ReactFrame frame) => _fail('message rate limit exceeded');

  @override
  Future<void>? _onFrame(ReactFrame frame) {
    final String? serverId = _serverId;
    if (serverId == null) return _register(frame);
    if (frame.type != ReactFrameType.data &&
        frame.type != ReactFrameType.error) {
      _fail('registered agent sent an unsupported frame type');
    } else {
      _broker.routeFromServer(serverId, _sink, frame);
    }
    return null;
  }

  Future<void> _register(ReactFrame frame) async {
    if (frame.type != ReactFrameType.register) {
      return _fail('agent must register before routing frames');
    }
    if (_answered) return _fail('agent registration nonce already consumed');
    _answered = true;
    final Object? pubKey = frame.payload?['pubKey'];
    final Object? signature = frame.payload?['sig'];
    if (pubKey is! String || signature is! String) {
      return _fail('agent registration is missing pubKey or sig');
    }
    final String? serverId = await _verifier.verify(
      nonce: _nonce,
      pubKey: pubKey,
      signature: signature,
    );
    if (_closed) return;
    if (serverId == null) return _fail('agent handshake verification failed');
    if (frame.serverId != null && frame.serverId != serverId) {
      return _fail('agent registration serverId does not match its public key');
    }
    if (!_broker.registerServer(serverId, _sink)) {
      return _fail('the relay is full');
    }
    _handshakeTimer.cancel();
    _serverId = serverId;
    _sink.send(
      ReactFrame(
        type: ReactFrameType.registered,
        serverId: serverId,
        payload: <String, Object?>{
          'maxFrameBytes': _broker.limits.maxFrameBytes,
          'requestTimeoutMillis': _broker.limits.requestTimeout.inMilliseconds,
        },
      ),
    );
  }

  @override
  void _release() {
    _handshakeTimer.cancel();
    final String? serverId = _serverId;
    if (serverId != null) _broker.unregisterServer(serverId, _sink);
  }
}

/// One `/react/app` connection: a subscription to one server, then requests. A
/// page whose server accepts no token of it within `signInTimeout` of
/// subscribing is closed.
final class ReactAppSession extends _ReactSession {
  final String? _address;
  late final Timer _subscriptionTimer;
  Timer? _signInTimer;
  String? _serverId;

  ReactAppSession({
    required ReactBroker broker,
    required ReactSink sink,
    this._address,
  }) : super(broker, sink, broker.limits.maxAppMessagesPerWindow) {
    _subscriptionTimer = Timer(
      broker.limits.subscriptionTimeout,
      () => _fail('app subscription timed out'),
    );
  }

  @override
  void _onOverRate(ReactFrame frame) {
    final String? serverId = _serverId;
    final String? requestId = frame.requestId;
    if (serverId == null ||
        frame.type != ReactFrameType.route ||
        requestId == null) {
      return;
    }
    _broker.rejectRateLimited(serverId, _sink, requestId);
  }

  @override
  Future<void>? _onFrame(ReactFrame frame) {
    final String? serverId = _serverId;
    if (serverId == null) {
      _subscribe(frame);
    } else if (frame.type != ReactFrameType.route ||
        frame.requestId == null ||
        (frame.serverId != null && frame.serverId != serverId)) {
      _fail('app sent an invalid routed request');
    } else {
      _broker.routeFromApp(serverId, _sink, frame);
    }
    return null;
  }

  void _subscribe(ReactFrame frame) {
    final String? serverId = frame.serverId;
    if (frame.type != ReactFrameType.subscribe ||
        serverId == null ||
        !_serverIdPattern.hasMatch(serverId)) {
      return _fail('app must subscribe with a valid serverId');
    }
    final String? refused = _broker.subscribeApp(
      serverId,
      _sink,
      address: _address,
    );
    if (refused != null) return _fail(refused);
    _subscriptionTimer.cancel();
    _serverId = serverId;
    _signInTimer = Timer(_broker.limits.signInTimeout, () {
      if (!_broker.isSignedIn(_sink)) _fail('app did not sign in in time');
    });
  }

  @override
  void _release() {
    _subscriptionTimer.cancel();
    _signInTimer?.cancel();
    _broker.unregisterApp(_sink);
  }
}
