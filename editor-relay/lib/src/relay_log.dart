/// Everything the relay writes. It takes names and numbers of the relay's own,
/// so no frame, token, address or origin of a caller can reach a log.
final class RelayLog {
  final void Function(String line) _write;
  final Map<String, int> _events = <String, int>{};
  String _lastCounts = '';

  RelayLog(this._write);

  void started(int port, int origins, {required bool handsOver}) => _write(
    'editor-relay listening on port $port for $origins origins, '
    'handover ${handsOver ? 'on' : 'off'}',
  );

  void stopping() => _write('editor-relay stopping');

  void replaced(int connections) =>
      _write('editor-relay replaced, closing $connections connections');

  void returned() => _write('editor-relay in service again');

  /// A connection the relay turned away or closed, by its reason.
  void refused(String reason) => _count('refused-$reason');

  /// A fault. Its text could hold what a caller sent, so only its type counts.
  void failed(Object error) => _count('failed-${error.runtimeType}');

  void _count(String event) =>
      _events.update(event, (int seen) => seen + 1, ifAbsent: () => 1);

  /// Writes [counts] and the events since the last report on one line, or
  /// nothing when neither changed.
  void report(Map<String, int> counts) {
    final String now = _pairs(counts);
    if (now == _lastCounts && _events.isEmpty) return;
    _lastCounts = now;
    _write(<String>[now, if (_events.isNotEmpty) _pairs(_events)].join(' '));
    _events.clear();
  }

  static String _pairs(Map<String, int> values) => values.entries
      .map((MapEntry<String, int> entry) => '${entry.key}=${entry.value}')
      .join(' ');
}
