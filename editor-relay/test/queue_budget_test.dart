import 'dart:async';

import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

/// A connection that takes nothing.
final class _StuckSocket implements FrameSocket {
  bool destroyed = false;

  @override
  Future<void> send(String frame) => Completer<void>().future;

  @override
  Future<void> close(int code, String reason) async {}

  @override
  void destroy() => destroyed = true;
}

void main() {
  late QueueBudget budget;
  late List<String> evicted;

  (ChannelQueue, _StuckSocket) open(String name) {
    final _StuckSocket socket = _StuckSocket();
    final ChannelQueue queue = ChannelQueue(
      socket,
      budget: budget,
      maximumFrames: 100,
      maximumBytes: 1000,
      closeGrace: const Duration(milliseconds: 200),
    );
    queue.onEvicted = () {
      evicted.add(name);
      queue.closeAfter('bye', 'full');
    };
    return (queue, socket);
  }

  setUp(() {
    budget = QueueBudget(100);
    evicted = <String>[];
  });

  test('should end the connection with the most waiting bytes', () async {
    final (ChannelQueue small, _) = open('small');
    final (ChannelQueue large, _StuckSocket stuck) = open('large');
    final (ChannelQueue last, _) = open('last');
    small.add('x' * 20);
    large
      ..add('x' * 30)
      ..add('x' * 30);
    last.add('x' * 20);
    await pumpEventQueue();
    expect(budget.bytes, 100);
    expect(evicted, isEmpty, reason: 'the bound itself is allowed');
    last.add('x');
    await pumpEventQueue();
    expect(evicted, <String>['large']);
    expect(budget.bytes, 41);
    expect(small.closing || last.closing, isFalse);
    expect(stuck.destroyed, isFalse, reason: 'the error frame may still go');
    await Future<void>.delayed(const Duration(milliseconds: 250));
    expect(stuck.destroyed, isTrue);
  });

  test('should end as many connections as it takes, never mid-send', () async {
    final (ChannelQueue first, _) = open('first');
    final (ChannelQueue second, _) = open('second');
    final (ChannelQueue third, _) = open('third');
    first.add('x' * 60);
    second.add('x' * 90);
    third.add('x' * 70);
    expect(evicted, isEmpty);
    await pumpEventQueue();
    expect(evicted, <String>['second', 'third']);
    expect(budget.bytes, 60);
  });

  test('should forget a connection that ended', () async {
    final (ChannelQueue queue, _) = open('gone');
    queue
      ..add('x' * 50)
      ..add('x' * 40)
      ..markClosed();
    expect(budget.bytes, 0);
    expect(queue.queuedBytes, 0);
  });

  test('should cut a connection that already ends but takes nothing', () async {
    final (ChannelQueue ending, _StuckSocket stuck) = open('ending');
    ending
      ..add('x' * 90)
      ..closeAfter('bye', 'policy');
    final (ChannelQueue other, _) = open('other');
    other.add('x' * 50);
    await pumpEventQueue();
    expect(evicted, isEmpty);
    expect(stuck.destroyed, isTrue);
    expect(budget.bytes, 50);
  });
}
