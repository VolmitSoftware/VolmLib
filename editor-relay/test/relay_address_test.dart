import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

void main() {
  test('should count an IPv6 address by its /64', () {
    expect(addressKey('2001:db8:1:2::1'), addressKey('2001:db8:1:2:ffff::9'));
    expect(addressKey('2001:db8:1:2::1'), isNot(addressKey('2001:db8:1:3::1')));
    expect(addressKey('203.0.113.9'), '203.0.113.9');
    expect(addressKey('unknown'), 'unknown');
  });

  test('should take the entry the outermost trusted proxy appended', () {
    expect(forwardedAddress('6.6.6.6, 203.0.113.9', 1), '203.0.113.9');
    expect(
      forwardedAddress('6.6.6.6, 203.0.113.9, 10.0.0.2', 2),
      '203.0.113.9',
    );
    expect(
      forwardedAddress('203.0.113.9', 2),
      isNull,
      reason: 'fewer entries than trusted hops',
    );
    expect(forwardedAddress('6.6.6.6, not-an-address', 1), isNull);
    expect(
      forwardedAddress('6.6.6.6', 0),
      isNull,
      reason: 'no trusted proxy: the header is ignored',
    );
    expect(forwardedAddress(null, 1), isNull);
  });

  test('should count connections per address and in total', () {
    final ConnectionCounts counts = ConnectionCounts(
      maximum: 3,
      maximumPerAddress: 2,
    );
    expect(counts.enter('2001:db8:1:2::1'), isTrue);
    expect(counts.enter('2001:db8:1:2::2'), isTrue);
    expect(counts.enter('2001:db8:1:2::3'), isFalse);
    expect(counts.enter('203.0.113.9'), isTrue);
    expect(counts.enter('203.0.113.10'), isFalse, reason: 'three in total');
    counts.leave('2001:db8:1:2::1');
    expect(counts.enter('203.0.113.10'), isTrue);
    counts
      ..leave('2001:db8:1:2::2')
      ..leave('203.0.113.9');
    expect(counts.enter('2001:db8:1:2::4'), isTrue);
    expect(counts.enter('2001:db8:1:2::5'), isTrue);
  });
}
