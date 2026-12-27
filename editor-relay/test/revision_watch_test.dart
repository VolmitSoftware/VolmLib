import 'dart:async';

import 'package:editor_relay/editor_relay.dart';
import 'package:fake_async/fake_async.dart';
import 'package:test/test.dart';

const String _own = 'gloss-relay-00011-abc';
const String _next = 'gloss-relay-00012-xyz';

/// A relay of revision [_own] whose public address gives [answers] in turn, the
/// last one for good. An answer that is no text is thrown.
final class _Watched {
  final List<Object?> answers;
  final List<Duration> asked = <Duration>[];
  final List<Duration> replacedAt = <Duration>[];
  final FakeAsync _clock;
  bool connected = true;
  late final RevisionWatch watch = RevisionWatch(
    own: _own,
    ask: _answer,
    connected: () => connected,
    onReplaced: () => replacedAt.add(_clock.elapsed),
  )..start();

  _Watched(this._clock, this.answers) {
    watch;
  }

  Future<String?> _answer() async {
    asked.add(_clock.elapsed);
    final Object? answer = answers.length > 1
        ? answers.removeAt(0)
        : answers.single;
    if (answer is String?) return answer;
    throw answer;
  }
}

void main() {
  test('should hand over after three answers of another revision', () {
    fakeAsync((FakeAsync clock) {
      final _Watched relay = _Watched(clock, <Object?>[_own, _next]);
      clock.elapse(const Duration(seconds: 59));
      expect(relay.replacedAt, isEmpty);
      expect(relay.watch.replaced, isFalse);
      clock.elapse(const Duration(minutes: 5));
      expect(relay.replacedAt, <Duration>[const Duration(seconds: 60)]);
      expect(relay.watch.replaced, isTrue);
      expect(relay.asked.take(3), const <Duration>[
        Duration(seconds: 15),
        Duration(seconds: 30),
        Duration(seconds: 45),
      ]);
    });
  });

  test('should start to count again after anything but that answer', () {
    for (final Object? between in <Object?>[
      _own,
      null,
      'gloss-relay-00013-new',
      TimeoutException('too slow'),
      StateError('no network'),
    ]) {
      fakeAsync((FakeAsync clock) {
        final _Watched relay = _Watched(clock, <Object?>[
          _next,
          _next,
          between,
          _next,
          _next,
          _own,
        ]);
        clock.elapse(const Duration(hours: 1));
        expect(relay.replacedAt, isEmpty, reason: '$between');
      });
    }
  });

  test('should keep a relay that cannot reach itself', () {
    for (final Object? answer in <Object?>[null, StateError('down')]) {
      fakeAsync((FakeAsync clock) {
        final _Watched relay = _Watched(clock, <Object?>[answer]);
        clock.elapse(const Duration(days: 1));
        expect(relay.replacedAt, isEmpty);
        expect(relay.watch.replaced, isFalse);
      });
    }
  });

  test('should ask nothing while nobody is connected', () {
    fakeAsync((FakeAsync clock) {
      final _Watched relay = _Watched(clock, <Object?>[_next]);
      clock.elapse(const Duration(seconds: 30));
      relay.connected = false;
      clock.elapse(const Duration(minutes: 10));
      expect(relay.asked, hasLength(2));
      relay.connected = true;
      clock.elapse(const Duration(seconds: 30));
      expect(relay.replacedAt, isEmpty, reason: 'the pause ends the row');
      clock.elapse(const Duration(seconds: 15));
      expect(relay.replacedAt, hasLength(1));
    });
  });

  test('should serve again after a roll back to it', () {
    fakeAsync((FakeAsync clock) {
      final _Watched relay = _Watched(clock, <Object?>[
        _next,
        _next,
        _next,
        null,
        StateError('down'),
        _own,
      ]);
      clock.elapse(const Duration(seconds: 45));
      relay.connected = false;
      expect(relay.watch.replaced, isTrue);
      clock.elapse(const Duration(seconds: 30));
      expect(relay.watch.replaced, isTrue, reason: 'errors change nothing');
      clock.elapse(const Duration(seconds: 15));
      expect(relay.watch.replaced, isFalse);
      expect(relay.replacedAt, hasLength(1));
    });
  });

  test('should ask one question at a time and stop when told', () {
    fakeAsync((FakeAsync clock) {
      int asked = 0;
      final Completer<String?> answer = Completer<String?>();
      final RevisionWatch watch = RevisionWatch(
        own: _own,
        ask: () {
          asked++;
          return answer.future;
        },
        connected: () => true,
        onReplaced: () {},
      )..start();
      clock.elapse(const Duration(minutes: 1));
      expect(asked, 1);
      answer.complete(null);
      clock.elapse(const Duration(seconds: 15));
      expect(asked, 2);
      watch.stop();
      clock.elapse(const Duration(minutes: 1));
      expect(asked, 2);
    });
  });
}
