/// The protocol of one connection.
abstract interface class SocketSession {
  /// Takes one text frame. A returned future holds back the frames after it.
  Future<void>? onText(String text);

  void onBinary();

  /// The connection ended.
  void onDone();
}

/// Counts frames in fixed windows.
final class MessageRateLimiter {
  final int _maximum;
  final Duration _window;
  final Stopwatch _clock = Stopwatch()..start();
  int _count = 0;

  MessageRateLimiter(this._maximum, this._window);

  bool allow() {
    if (_clock.elapsed >= _window) {
      _clock.reset();
      _count = 0;
    }
    if (_count >= _maximum) return false;
    _count++;
    return true;
  }
}
