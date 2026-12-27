import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

/// Asks for the revision that answers at the relay's public address. Null, or
/// an error, when nothing there names one.
typedef AskRevision = Future<String?> Function();

final RegExp _revisionName = RegExp(r'^[a-z][a-z0-9-]{0,62}$');

/// The revision that answers `GET /revision` at [address], or null for any
/// answer that names none.
Future<String?> askRevision(
  Uri address, {
  Duration timeout = const Duration(seconds: 5),
}) async {
  final HttpClient client = HttpClient();
  try {
    return await _read(client, address.resolve('/revision')).timeout(timeout);
  } finally {
    client.close(force: true);
  }
}

Future<String?> _read(HttpClient client, Uri url) async {
  final HttpClientRequest request = await client.getUrl(url)
    ..followRedirects = false;
  final HttpClientResponse response = await request.close();
  if (response.statusCode != HttpStatus.ok) return null;
  final BytesBuilder body = BytesBuilder();
  await for (final List<int> bytes in response) {
    body.add(bytes);
    if (body.length > 64) return null;
  }
  final String name = latin1.decode(body.takeBytes());
  return _revisionName.hasMatch(name) ? name : null;
}

/// Notices that the relay's public address leads to another revision, whose
/// instance knows none of the connections open here.
final class RevisionWatch {
  static const Duration interval = Duration(seconds: 15);

  /// Answers in a row that have to name the same other revision.
  static const int confirmations = 3;

  final String _own;
  final AskRevision _ask;
  final bool Function() _connected;
  final void Function() _onReplaced;
  final void Function()? _onReturned;
  Timer? _timer;
  String? _other;
  int _seen = 0;
  bool _asking = false;
  bool _replaced = false;

  RevisionWatch({
    required this._own,
    required this._ask,
    required this._connected,
    required this._onReplaced,
    this._onReturned,
  });

  /// True from the last confirmation until this revision answers again.
  bool get replaced => _replaced;

  void start() => _timer ??= Timer.periodic(interval, (Timer _) => _check());

  void stop() => _timer?.cancel();

  Future<void> _check() async {
    if (_asking) return;
    // A replaced relay has no connections and asks on: a roll back can lead to
    // it while it still runs.
    if (!_connected() && !_replaced) return _startOver();
    _asking = true;
    String? answer;
    try {
      answer = await _ask();
    } on Object {
      // No answer says nothing about the revision.
    }
    _asking = false;
    if (answer == null || answer == _own) {
      _startOver();
      if (answer == null || !_replaced) return;
      _replaced = false;
      _onReturned?.call();
      return;
    }
    _seen = answer == _other ? _seen + 1 : 1;
    _other = answer;
    if (_replaced || _seen < confirmations) return;
    _replaced = true;
    _onReplaced();
  }

  void _startOver() {
    _other = null;
    _seen = 0;
  }
}
