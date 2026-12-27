import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'support.dart';

void main() {
  final Map<String, Object?> golden =
      readFixture('handshakes.json')! as Map<String, Object?>;
  final List<Map<String, Object?>> handshakes =
      (golden['handshakes']! as List<Object?>).cast<Map<String, Object?>>();
  final String nonce = golden['nonce']! as String;
  final String key = golden['serverKey']! as String;

  Future<TestServer> goldenServer(String product) => TestServer.create(
    product: product,
    seed: (golden['seedBytes']! as List<Object?>).cast<int>(),
  );

  test('should derive the fingerprint as the SHA-256 of the raw key', () {
    final List<int> raw = List<int>.generate(32, (int index) => index);
    expect(
      fingerprintOf(raw),
      'sha256:630dcd2966c4336691125448bbb25b4ff412a49c732db2c8abc1b8581bd710dd',
    );
  });

  test('should cover every product whose servers register', () {
    expect(
      handshakes.map((Map<String, Object?> entry) => entry['product']),
      <String>['gloss', 'animus', 'iris'],
    );
    expect(challengePrefixes, <String>{
      for (final Map<String, Object?> entry in handshakes)
        '${entry['product']}-relay/1 ',
    });
  });

  for (final Map<String, Object?> handshake in handshakes) {
    final String product = handshake['product']! as String;
    final String signature = handshake['signature']! as String;

    test('should reproduce the $product golden from its seed', () async {
      final TestServer server = await goldenServer(product);
      expect(server.serverKey, key);
      expect(server.fingerprint, golden['fingerprint']);
      expect(await server.sign(nonce), signature);
    });

    test('should accept the $product golden and refuse altered ones', () async {
      final ChallengeVerifier verifier = ChallengeVerifier();
      Future<bool> verify({String? nonceSent, String? signed, String? by}) =>
          verifier.verify(
            nonce: nonceSent ?? nonce,
            serverKey: by ?? key,
            signature: signed ?? signature,
          );
      expect(await verify(), isTrue);
      final String altered = signature.startsWith('A')
          ? 'B${signature.substring(1)}'
          : 'A${signature.substring(1)}';
      expect(await verify(signed: altered), isFalse);
      expect(await verify(nonceSent: verifier.issueNonce()), isFalse);
      expect(await verify(by: 'short'), isFalse);
    });
  }

  test(
    'should accept the register fixture for the challenge fixture',
    () async {
      final Map<String, Object?> challenge =
          readFixture('relay/relay-challenge.0.json')! as Map<String, Object?>;
      final Map<String, Object?> register =
          readFixture('relay/relay-register.0.json')! as Map<String, Object?>;
      expect(
        await ChallengeVerifier().verify(
          nonce: challenge['nonce']! as String,
          serverKey: register['serverKey']! as String,
          signature: register['signature']! as String,
        ),
        isTrue,
      );
    },
  );

  test('should refuse signatures a server makes for something else', () async {
    for (final String prefix in <String>[
      'iris-editor-proof/1 ',
      'gloss-editor-proof/1 ',
      'other-relay/1 ',
      '',
    ]) {
      final TestServer server = await goldenServer('iris');
      expect(
        await ChallengeVerifier().verify(
          nonce: nonce,
          serverKey: server.serverKey,
          signature: await server.signText('$prefix$nonce'),
        ),
        isFalse,
        reason: prefix,
      );
    }
  });

  test('should refuse keys that are no curve point', () async {
    for (final int last in <int>[0, 0x7f, 0xff]) {
      for (int first = 0; first < 16; first++) {
        expect(
          await ChallengeVerifier().verify(
            nonce: nonce,
            serverKey: encodeBase64Url(<int>[
              first,
              ...List<int>.filled(30, last),
              last,
            ]),
            signature: handshakes.first['signature']! as String,
          ),
          isFalse,
          reason: '$first $last',
        );
      }
    }
  });

  test('should issue distinct 32-byte nonces', () {
    final ChallengeVerifier verifier = ChallengeVerifier();
    final String first = verifier.issueNonce();
    expect(first, hasLength(43));
    expect(decodeBase64Url(first), hasLength(32));
    expect(verifier.issueNonce(), isNot(first));
  });
}
