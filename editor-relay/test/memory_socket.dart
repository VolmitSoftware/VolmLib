import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

/// One end of a connection inside this process: what one end adds, the other
/// reads. No port is opened.
final class MemorySocket extends StreamView<Uint8List> implements Socket {
  final StreamController<Uint8List> _incoming;
  final Completer<void> _done = Completer<void>();
  final Completer<String> _head = Completer<String>();
  final BytesBuilder _headBytes = BytesBuilder();
  late final MemorySocket _peer;
  Completer<void>? _held;

  /// Bytes the other end has written to this one.
  int received = 0;

  MemorySocket._(this._incoming) : super(_incoming.stream);

  /// The relay's end and the caller's end. Unless [raw], the caller's end keeps
  /// the HTTP head of the upgrade out of its stream, see [head].
  static (MemorySocket, MemorySocket) pair({bool raw = false}) {
    final MemorySocket relay = MemorySocket._(StreamController<Uint8List>());
    final MemorySocket caller = MemorySocket._(StreamController<Uint8List>());
    relay
      .._peer = caller
      .._head.complete('');
    caller._peer = relay;
    if (raw) caller._head.complete('');
    return (relay, caller);
  }

  /// The upgrade's status line and headers.
  Future<String> get head => _head.future;

  /// Takes no more bytes, like a reader whose buffers are full.
  void hold() => _held ??= Completer<void>();

  void release() {
    _held?.complete();
    _held = null;
  }

  void _deliver(List<int> data) {
    received += data.length;
    if (_incoming.isClosed) return;
    if (_head.isCompleted) return _incoming.add(Uint8List.fromList(data));
    _headBytes.add(data);
    final Uint8List bytes = _headBytes.toBytes();
    final int end = latin1.decode(bytes).indexOf('\r\n\r\n');
    if (end < 0) return;
    _head.complete(latin1.decode(bytes.sublist(0, end)));
    if (bytes.length > end + 4) _incoming.add(bytes.sublist(end + 4));
  }

  void _end() {
    if (!_incoming.isClosed) unawaited(_incoming.close());
    if (!_done.isCompleted) _done.complete();
  }

  @override
  void add(List<int> data) => _peer._deliver(data);

  @override
  Future<void> addStream(Stream<List<int>> stream) {
    final Completer<void> taken = Completer<void>();
    late final StreamSubscription<List<int>> subscription;
    subscription = stream.listen(
      (List<int> data) {
        _peer._deliver(data);
        final Completer<void>? held = _peer._held;
        if (held != null) subscription.pause(held.future);
      },
      onError: taken.completeError,
      onDone: taken.complete,
      cancelOnError: true,
    );
    return taken.future;
  }

  @override
  Future<void> flush() async {}

  @override
  Future<void> close() async {
    if (!_peer._incoming.isClosed) unawaited(_peer._incoming.close());
    if (!_done.isCompleted) _done.complete();
  }

  @override
  void destroy() {
    _end();
    _peer._end();
  }

  @override
  Future<void> get done => _done.future;

  @override
  void write(Object? object) => add(utf8.encode('$object'));

  @override
  bool setOption(SocketOption option, bool enabled) => true;

  @override
  InternetAddress get address => InternetAddress.loopbackIPv4;

  @override
  InternetAddress get remoteAddress => InternetAddress.loopbackIPv4;

  @override
  int get port => 1;

  @override
  int get remotePort => 2;

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

/// A listener inside this process, for an [HttpServer] without a port.
final class MemoryServerSocket extends StreamView<Socket>
    implements ServerSocket {
  final StreamController<Socket> _callers;

  MemoryServerSocket._(this._callers) : super(_callers.stream);

  factory MemoryServerSocket() =>
      MemoryServerSocket._(StreamController<Socket>());

  /// Opens a connection and returns the caller's end.
  Future<MemorySocket> dial() async {
    if (_callers.isClosed) throw const SocketException('not listening');
    final (MemorySocket relay, MemorySocket caller) = MemorySocket.pair(
      raw: true,
    );
    _callers.add(relay);
    return caller;
  }

  @override
  InternetAddress get address => InternetAddress.loopbackIPv4;

  @override
  int get port => 1;

  @override
  Future<ServerSocket> close() async {
    unawaited(_callers.close());
    return this;
  }
}
