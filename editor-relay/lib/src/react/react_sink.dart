import 'package:editor_relay/src/channel_queue.dart';
import 'package:editor_relay/src/react/react_frame.dart';

/// One WebSocket connection as React's broker sees it.
abstract interface class ReactSink {
  /// Bytes sent to the connection that it has not taken yet.
  int get queuedBytes;

  /// Queues one frame. Frames after [closeWithError] are dropped.
  void send(ReactFrame frame);

  /// Sends an error frame and closes the connection.
  void closeWithError(String message);
}

/// A [ReactSink] over one WebSocket.
final class ReactChannelSink implements ReactSink {
  final ChannelQueue _queue;
  final void Function() _onRefused;

  /// [onRefused] is called when an error ends the connection.
  ReactChannelSink(this._queue, {required this._onRefused}) {
    _queue.onEvicted = () => closeWithError('outbound queue limit exceeded');
  }

  @override
  int get queuedBytes => _queue.queuedBytes;

  @override
  void send(ReactFrame frame) {
    if (!_queue.add(frame.encode())) {
      closeWithError('outbound queue limit exceeded');
    }
  }

  @override
  void closeWithError(String message) {
    if (_queue.closing) return;
    _queue.closeAfter(
      ReactFrame(
        type: ReactFrameType.error,
        payload: <String, Object?>{'message': message},
      ).encode(),
      'relay policy violation',
    );
    _onRefused();
  }
}
