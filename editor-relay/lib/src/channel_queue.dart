import 'dart:async';
import 'dart:collection';
import 'dart:io';

import 'package:editor_relay/src/frame_guard.dart';
import 'package:editor_relay/src/queue_budget.dart';

/// Close code sent after an error frame.
const int policyCloseCode = 4008;

/// The sending half of one WebSocket.
abstract interface class FrameSocket {
  /// Completes once the connection took [frame], which a slow reader delays.
  Future<void> send(String frame);

  Future<void> close(int code, String reason);

  /// Cuts the connection without a word.
  void destroy();
}

final class WebSocketFrames implements FrameSocket {
  final WebSocket _socket;
  final Socket _connection;

  /// [_connection] carries [_socket].
  const WebSocketFrames(this._socket, this._connection);

  // add() would buffer without bound; addStream() waits for the reader.
  @override
  Future<void> send(String frame) =>
      _socket.addStream(Stream<String>.value(frame));

  @override
  Future<void> close(int code, String reason) async {
    try {
      await _socket.close(code, reason);
    } on Object {
      // The peer is gone already.
    }
  }

  @override
  void destroy() => _connection.destroy();
}

/// The frames waiting for one WebSocket, bounded in number and in bytes.
final class ChannelQueue {
  final FrameSocket _socket;
  final QueueBudget _budget;
  final int maximumFrames;
  final int maximumBytes;

  /// Time for the last frames of a connection that ends. A reader that takes
  /// nothing would keep them, and its socket, for good.
  final Duration closeGrace;

  /// Ends the connection with an error when the budget needs its bytes.
  void Function()? onEvicted;
  final Queue<(String, int)> _waiting = Queue<(String, int)>();
  int _waitingBytes = 0;
  int _sendingBytes = 0;
  Future<void>? _sending;
  Completer<void>? _drained;
  Timer? _grace;
  String? _policyReason;
  bool _evicted = false;
  bool _closing = false;
  bool _closed = false;

  ChannelQueue(
    this._socket, {
    required this._budget,
    required this.maximumFrames,
    required this.maximumBytes,
    this.closeGrace = const Duration(seconds: 5),
  });

  /// Bytes the connection has not taken yet.
  int get queuedBytes => _waitingBytes + _sendingBytes;

  /// True once the queue takes no more frames because the connection ends.
  bool get closing => _closing;

  /// True from a quarter of either bound on.
  bool get congested =>
      _waiting.length * 4 >= maximumFrames || queuedBytes * 4 >= maximumBytes;

  bool get _full =>
      _waiting.length >= maximumFrames || queuedBytes >= maximumBytes;

  /// Queues [frame]. False when the queue is full; a frame for a connection
  /// that ends is dropped.
  bool add(String frame) {
    if (_closing) return true;
    if (_full) return false;
    _push(frame);
    return true;
  }

  /// Sends [frame] as the last one and closes with [policyCloseCode]. A full
  /// queue is dropped first.
  void closeAfter(String frame, String reason) {
    if (_closing) return;
    if (_full) _clear();
    _closing = true;
    _policyReason = reason;
    _push(frame);
    _limitClosing();
  }

  /// Drops what waits, lets the frame being sent finish and closes.
  Future<void> closeNow(int code, String reason) async {
    _closing = true;
    _clear();
    _limitClosing();
    await _sending;
    if (_closed) return;
    _closed = true;
    await _socket.close(code, reason);
  }

  /// The WebSocket ended by itself.
  void markClosed() {
    _closing = true;
    _closed = true;
    _grace?.cancel();
    _sendingBytes = 0;
    _clear();
    _notifyDrained();
  }

  /// Drops what waits and ends the connection. The budget has forgotten it.
  void evict() {
    _evicted = true;
    _clear();
    if (_closing) {
      _socket.destroy();
    } else {
      onEvicted?.call();
    }
  }

  void _limitClosing() {
    if (_closed) return;
    _grace ??= Timer(closeGrace, _socket.destroy);
  }

  void _report() {
    if (!_evicted) _budget.update(this, queuedBytes);
  }

  /// Completes when nothing waits any more or the connection ended.
  Future<void> whenDrained() {
    if (_sending == null || _closed) return Future<void>.value();
    return (_drained ??= Completer<void>()).future;
  }

  void _push(String frame) {
    final int bytes = utf8Length(frame);
    _waiting.add((frame, bytes));
    _waitingBytes += bytes;
    _report();
    _sending ??= _drain();
  }

  void _clear() {
    _waiting.clear();
    _waitingBytes = 0;
    _report();
  }

  void _notifyDrained() {
    _drained?.complete();
    _drained = null;
  }

  Future<void> _drain() async {
    try {
      while (_waiting.isNotEmpty) {
        final (String frame, int bytes) = _waiting.removeFirst();
        _waitingBytes -= bytes;
        _sendingBytes = bytes;
        await _socket.send(frame);
        _sendingBytes = 0;
        _report();
      }
    } on Object {
      markClosed();
    }
    _sending = null;
    _notifyDrained();
    final String? reason = _policyReason;
    if (reason == null || _closed) return;
    _closed = true;
    await _socket.close(policyCloseCode, reason);
  }
}
