import 'dart:convert';
import 'dart:io';

import 'package:cryptography/cryptography.dart';
import 'package:editor_relay/editor_relay.dart';

String fixtureText(String relative) =>
    File('test/fixtures/$relative').readAsStringSync();

Object? readFixture(String relative) => jsonDecode(fixtureText(relative));

Map<String, Object?> fixtureObject(String relative) =>
    readFixture(relative)! as Map<String, Object?>;

/// Records what a broker sends to one connection.
final class FakeSink implements RelaySink {
  final List<Map<String, Object?>> frames = <Map<String, Object?>>[];
  String? closedCode;

  @override
  int queuedBytes = 0;

  @override
  void send(String frame) {
    if (closedCode != null) return;
    frames.add(jsonDecode(frame) as Map<String, Object?>);
  }

  @override
  void closeWithError(String code, String message) => closedCode ??= code;

  Map<String, Object?> get last => frames.last;

  List<Map<String, Object?>> ofType(String type) => frames
      .where((Map<String, Object?> frame) => frame['type'] == type)
      .toList();

  Map<String, Object?> take() => frames.removeAt(0);
}

/// An Ed25519 server identity of one product.
final class TestServer {
  final String product;
  final SimpleKeyPair keyPair;
  final List<int> publicKey;

  TestServer._(this.product, this.keyPair, this.publicKey);

  static Future<TestServer> create({
    String product = 'gloss',
    List<int>? seed,
  }) async {
    final Ed25519 algorithm = Ed25519();
    final SimpleKeyPair pair = seed == null
        ? await algorithm.newKeyPair()
        : await algorithm.newKeyPairFromSeed(seed);
    final SimplePublicKey key = await pair.extractPublicKey();
    return TestServer._(product, pair, key.bytes);
  }

  String get serverKey => encodeBase64Url(publicKey);
  String get fingerprint => fingerprintOf(publicKey);

  /// The same key as React encodes and names it.
  List<int> get spkiKey => <int>[...ed25519SpkiPrefix, ...publicKey];
  String get reactId => reactServerId(spkiKey);

  Future<String> sign(String nonce) => signText('$product-relay/1 $nonce');

  Future<String> signText(String text) => signBytes(utf8.encode(text));

  Future<String> signBytes(List<int> bytes) async {
    final Signature signature = await Ed25519().sign(bytes, keyPair: keyPair);
    return encodeBase64Url(signature.bytes);
  }

  Future<String> register(String nonce) async => jsonEncode(<String, Object?>{
    'type': 'register',
    'protocol': relayProtocol,
    'serverKey': serverKey,
    'signature': await sign(nonce),
  });

  Future<ReactFrame> reactRegister(String nonce) async => ReactFrame(
    type: ReactFrameType.register,
    serverId: reactId,
    payload: <String, Object?>{
      'pubKey': encodeBase64Url(spkiKey),
      'sig': await signBytes(decodeBase64Url(nonce)!),
    },
  );
}

String encode(Map<String, Object?> frame) => jsonEncode(frame);

Map<String, Object?> subscribe(String fingerprint) => <String, Object?>{
  'type': 'subscribe',
  'protocol': relayProtocol,
  'fingerprint': fingerprint,
};

Map<String, Object?> request(
  int id, {
  String method = 'GET',
  String path = '/v1/catalog',
  Map<String, String>? headers,
}) => <String, Object?>{
  'type': 'request',
  'id': id,
  'method': method,
  'path': path,
  'headers': headers ?? <String, String>{'Authorization': 'Bearer gls_x'},
};

Map<String, Object?> response(int id, {int status = 200, Object? body}) =>
    <String, Object?>{
      'type': 'response',
      'id': id,
      'status': status,
      'body': body ?? <String, Object?>{},
    };

/// Records what React's broker sends to one connection.
final class ReactFakeSink implements ReactSink {
  final List<ReactFrame> sent = <ReactFrame>[];
  String? closeMessage;

  @override
  int queuedBytes = 0;

  bool get closed => closeMessage != null;

  @override
  void send(ReactFrame frame) {
    if (!closed) sent.add(frame);
  }

  @override
  void closeWithError(String message) => closeMessage ??= message;

  List<ReactFrame> get replies => <ReactFrame>[
    for (final ReactFrame frame in sent)
      if (frame.type != ReactFrameType.status) frame,
  ];

  List<bool?> get statuses => <bool?>[
    for (final ReactFrame frame in sent)
      if (frame.type == ReactFrameType.status) frame.online,
  ];
}

ReactFrame reactRoute(
  String requestId, {
  String? serverId,
  String method = 'GET',
  String path = '/api/v1/identity',
  Map<String, Object?> headers = const <String, Object?>{
    'Authorization': 'Bearer test',
  },
  Object? body,
}) => ReactFrame(
  type: ReactFrameType.route,
  serverId: serverId,
  requestId: requestId,
  payload: <String, Object?>{
    'method': method,
    'path': path,
    'headers': headers,
    'body': ?body,
  },
);

ReactFrame reactReply(
  String requestId, {
  String? serverId,
  int status = 200,
  Map<String, Object?> body = const <String, Object?>{'ok': true},
}) => ReactFrame(
  type: ReactFrameType.data,
  serverId: serverId,
  requestId: requestId,
  payload: <String, Object?>{'status': status, 'body': body},
);
