import 'dart:convert';

import 'package:editor_relay/src/channel_queue.dart';
import 'package:editor_relay/src/relay_frame.dart';

/// One WebSocket connection as the broker sees it.
abstract interface class RelaySink {
  /// Bytes sent to the connection that it has not taken yet.
  int get queuedBytes;

  /// Queues one encoded JSON frame. Frames after [closeWithError] are dropped.
  void send(String frame);

  /// Sends a `relay-error` frame and closes the connection.
  void closeWithError(String code, String message);
}

/// A [RelaySink] over one WebSocket. A reader too slow for its queue gets a
/// `queue-full` error and a close instead of an unbounded buffer.
final class ChannelSink implements RelaySink {
  final ChannelQueue _queue;
  final void Function(String code) _onRefused;

  /// [onRefused] hears the code of the error that ends the connection.
  ChannelSink(this._queue, {required this._onRefused}) {
    _queue.onEvicted = () => closeWithError(
      RelayErrorCode.queueFull,
      'the relay has too much to send',
    );
  }

  @override
  int get queuedBytes => _queue.queuedBytes;

  @override
  void send(String frame) {
    if (!_queue.add(frame)) {
      closeWithError(RelayErrorCode.queueFull, 'send queue is full');
    }
  }

  @override
  void closeWithError(String code, String message) {
    if (_queue.closing) return;
    _queue.closeAfter(
      jsonEncode(RelayFrames.error(code, message)),
      'relay policy',
    );
    _onRefused(code);
  }
}
