import 'dart:async';

import 'package:editor_relay/src/channel_queue.dart';

/// The bytes that all connections together have not taken yet. When they pass
/// [maximum], the connection with the most of them goes.
final class QueueBudget {
  final int maximum;
  final Map<ChannelQueue, int> _queued = Map<ChannelQueue, int>.identity();
  int _bytes = 0;
  bool _checking = false;

  QueueBudget(this.maximum);

  int get bytes => _bytes;

  /// Takes the present size of [queue].
  void update(ChannelQueue queue, int bytes) {
    _bytes += bytes - (_queued[queue] ?? 0);
    if (bytes == 0) {
      _queued.remove(queue);
    } else {
      _queued[queue] = bytes;
    }
    if (_bytes <= maximum || _checking) return;
    _checking = true;
    // Later, so that no broker loses a connection in the middle of a send.
    scheduleMicrotask(_relieve);
  }

  void _relieve() {
    _checking = false;
    while (_bytes > maximum) {
      final ChannelQueue largest = _queued.entries
          .reduce(
            (
              MapEntry<ChannelQueue, int> most,
              MapEntry<ChannelQueue, int> next,
            ) => next.value > most.value ? next : most,
          )
          .key;
      update(largest, 0);
      largest.evict();
    }
  }
}
