import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

import 'support.dart';

void main() {
  final Map<String, Object?> golden = fixtureObject('react-handshake.json');
  final String nonce = golden['nonce']! as String;
  final String pubKey = golden['pubKey']! as String;
  final String signature = golden['sig']! as String;
  final ReactVerifier verifier = ReactVerifier();

  Future<String?> verify({String? sent, String? by, String? signed}) =>
      verifier.verify(
        nonce: sent ?? nonce,
        pubKey: by ?? pubKey,
        signature: signed ?? signature,
      );

  String changed(String base64) {
    final List<int> bytes = decodeBase64Url(base64)!.toList();
    bytes[0] ^= 0xff;
    return encodeBase64Url(bytes);
  }

  test('should name a server by the golden the plugin signed', () async {
    expect(await verify(), golden['serverId']);
  });

  test('should refuse any other nonce, key or signature', () async {
    expect(await verify(signed: changed(signature)), isNull);
    expect(await verify(sent: verifier.issueNonce()), isNull);
    expect(await verify(by: changed(pubKey)), isNull, reason: 'SPKI prefix');
    expect(await verify(by: '!!!not-valid-base64!!!'), isNull);
    expect(await verify(by: ''), isNull);
    expect(
      await verify(sent: encodeBase64Url(List<int>.filled(31, 0))),
      isNull,
    );
    expect(
      await verify(signed: encodeBase64Url(List<int>.filled(63, 0))),
      isNull,
    );
  });

  test('should refuse a key that is no point on the curve', () async {
    for (final int byte in <int>[0x00, 0x02, 0xff]) {
      expect(
        await verify(
          by: encodeBase64Url(<int>[
            ...ed25519SpkiPrefix,
            ...List<int>.filled(32, byte),
          ]),
        ),
        isNull,
      );
    }
  });

  test('should issue distinct 32-byte nonces without padding', () {
    final String first = verifier.issueNonce();
    expect(decodeBase64Url(first), hasLength(32));
    expect(first, matches(r'^[A-Za-z0-9_-]{43}$'));
    expect(verifier.issueNonce(), isNot(first));
  });
}
