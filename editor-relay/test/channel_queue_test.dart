import 'dart:async';
import 'dart:convert';

import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

/// A connection whose reader takes each frame only when the test lets it.
final class _SlowSocket implements FrameSocket {
  final List<String> delivered = <String>[];
  final List<Completer<void>> _waiting = <Completer<void>>[];
  Object? failure;
  int? closeCode;
  String? closeReason;
  bool destroyed = false;

  /// Lets the reader take up to [count] more frames.
  Future<void> read([int count = 1 << 30]) async {
    await pumpEventQueue();
    for (int index = 0; index < count && _waiting.isNotEmpty; index++) {
      _waiting.removeAt(0).complete();
      await pumpEventQueue();
    }
  }

  @override
  Future<void> send(String frame) async {
    final Completer<void> taken = Completer<void>();
    _waiting.add(taken);
    await taken.future;
    final Object? broken = failure;
    if (broken != null) throw broken;
    delivered.add(frame);
  }

  @override
  Future<void> close(int code, String reason) async {
    closeCode = code;
    closeReason = reason;
  }

  @override
  void destroy() => destroyed = true;
}

void main() {
  late _SlowSocket socket;
  late List<String> refusals;

  ChannelQueue queue({
    int frames = 256,
    int bytes = 1 << 24,
    Duration grace = const Duration(seconds: 5),
  }) => ChannelQueue(
    socket,
    budget: QueueBudget(1 << 30),
    maximumFrames: frames,
    maximumBytes: bytes,
    closeGrace: grace,
  );

  ChannelSink editorSink(ChannelQueue queue) =>
      ChannelSink(queue, onRefused: refusals.add);

  setUp(() {
    socket = _SlowSocket();
    refusals = <String>[];
  });

  test(
    'should deliver every frame in order to a reader that keeps up',
    () async {
      final ChannelQueue frames = queue(frames: 4);
      for (int index = 0; index < 10; index++) {
        expect(frames.add('$index'), isTrue);
        await socket.read();
      }
      expect(socket.delivered, <String>[for (int i = 0; i < 10; i++) '$i']);
      expect(frames.queuedBytes, 0);
      expect(socket.closeCode, isNull);
    },
  );

  test('should close a slow reader once its queue is full', () async {
    final ChannelSink sink = editorSink(queue(frames: 3));
    // One frame is in the socket; three more wait.
    for (int index = 0; index <= 5; index++) {
      sink.send('{"n":$index}');
    }
    expect(refusals, <String>[RelayErrorCode.queueFull]);
    await socket.read(1);
    expect(socket.delivered, <String>['{"n":0}']);
    expect(socket.closeCode, isNull, reason: 'the error frame goes first');
    await socket.read(1);
    expect(jsonDecode(socket.delivered.last), <String, Object?>{
      'type': 'error',
      'code': 'queue-full',
      'message': 'send queue is full',
    });
    expect(socket.delivered, hasLength(2), reason: 'the backlog is dropped');
    expect(socket.closeCode, policyCloseCode);
    expect(socket.closeReason, 'relay policy');
  });

  test('should bound a queue by the UTF-8 bytes in it', () async {
    final ChannelQueue frames = queue(bytes: 100);
    expect(frames.add('é' * 40), isTrue);
    expect(frames.queuedBytes, 80);
    expect(frames.add('a' * 20), isTrue);
    expect(frames.add('a'), isFalse);
    await socket.read(1);
    expect(frames.queuedBytes, 20);
    expect(frames.add('a'), isTrue);
  });

  test('should tell a waiting reader when the backlog is gone', () async {
    final ChannelQueue frames = queue(frames: 8);
    expect(frames.congested, isFalse);
    for (int index = 0; index < 3; index++) {
      frames.add('$index');
    }
    expect(frames.congested, isTrue, reason: 'a quarter waits');
    bool drained = false;
    unawaited(frames.whenDrained().then((void _) => drained = true));
    await socket.read(2);
    expect(drained, isFalse);
    await socket.read();
    expect(drained, isTrue);
    await frames.whenDrained();
  });

  test('should send nothing after an error frame', () async {
    final ChannelSink sink = editorSink(queue(frames: 2))
      ..closeWithError(RelayErrorCode.timeout, 'subscribe timed out')
      ..closeWithError(RelayErrorCode.capacity, 'second')
      ..send('{}');
    await socket.read();
    expect(socket.delivered, hasLength(1));
    expect(socket.closeCode, policyCloseCode);
    expect(refusals, <String>[RelayErrorCode.timeout]);
    expect(sink.queuedBytes, 0);
  });

  test(
    'should let the frame being sent finish before a restart close',
    () async {
      final ChannelQueue frames = queue()
        ..add('first')
        ..add('second');
      final Future<void> closed = frames.closeNow(1001, 'relay restarting');
      frames.add('third');
      await pumpEventQueue();
      expect(socket.closeCode, isNull);
      await socket.read();
      await closed;
      expect(socket.delivered, <String>['first']);
      expect(socket.closeCode, 1001);
    },
  );

  test('should cut a connection that never takes its last frame', () async {
    for (final Future<void>? Function(ChannelQueue) end
        in <Future<void>? Function(ChannelQueue)>[
          (ChannelQueue frames) {
            frames.closeAfter('bye', 'policy');
            return null;
          },
          (ChannelQueue frames) => frames.closeNow(1001, 'relay restarting'),
        ]) {
      socket = _SlowSocket();
      final ChannelQueue frames = queue(
        grace: const Duration(milliseconds: 200),
      )..add('stuck');
      final Future<void>? closed = end(frames);
      if (closed != null) unawaited(closed);
      await pumpEventQueue();
      expect(socket.destroyed, isFalse);
      await Future<void>.delayed(const Duration(milliseconds: 250));
      expect(socket.destroyed, isTrue);
    }
  });

  test('should forget its frames when the connection breaks', () async {
    final ChannelQueue frames = queue()
      ..add('first')
      ..add('second');
    socket.failure = StateError('reset');
    await socket.read();
    expect(frames.queuedBytes, 0);
    expect(frames.closing, isTrue);
    expect(socket.closeCode, isNull);
    await frames.whenDrained();
    await frames.closeNow(1001, 'relay restarting');
    expect(socket.closeCode, isNull, reason: 'there is nobody to tell');
  });

  test('should report React errors in React\'s frame', () async {
    int refused = 0;
    final ReactChannelSink sink = ReactChannelSink(
      queue(frames: 1),
      onRefused: () => refused++,
    );
    for (int index = 0; index < 3; index++) {
      sink.send(ReactFrame(type: ReactFrameType.data, requestId: '$index'));
    }
    await socket.read();
    expect(socket.delivered, <String>[
      '{"type":"data","requestId":"0"}',
      '{"type":"error","payload":{"message":"outbound queue limit exceeded"}}',
    ]);
    expect(socket.closeCode, 4008);
    expect(socket.closeReason, 'relay policy violation');
    expect(refused, 1);
  });
}
