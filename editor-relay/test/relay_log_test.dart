import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

void main() {
  test('should write counts only when something changed', () {
    final List<String> lines = <String>[];
    final RelayLog log = RelayLog(lines.add);
    log
      ..started(8080, 12, handsOver: true)
      ..report(<String, int>{'servers': 0})
      ..report(<String, int>{'servers': 0})
      ..report(<String, int>{'servers': 1})
      ..refused('origin')
      ..refused('origin')
      ..failed(const FormatException('203.0.113.9 Bearer irs_x'))
      ..report(<String, int>{'servers': 1})
      ..report(<String, int>{'servers': 1})
      ..replaced(7)
      ..returned()
      ..started(8080, 1, handsOver: false)
      ..stopping();
    expect(lines, <String>[
      'editor-relay listening on port 8080 for 12 origins, handover on',
      'servers=0',
      'servers=1',
      'servers=1 refused-origin=2 failed-FormatException=1',
      'editor-relay replaced, closing 7 connections',
      'editor-relay in service again',
      'editor-relay listening on port 8080 for 1 origins, handover off',
      'editor-relay stopping',
    ]);
  });
}
