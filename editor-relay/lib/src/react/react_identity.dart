import 'dart:math';

import 'package:crypto/crypto.dart';
import 'package:cryptography/cryptography.dart';
import 'package:editor_relay/src/server_identity.dart';

/// The SPKI encoding of an Ed25519 key up to its 32 raw bytes.
const List<int> ed25519SpkiPrefix = <int>[
  0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, //
  0x2b, 0x65, 0x70, 0x03, 0x21, 0x00,
];

/// The id a React server is registered and routed under: the hex SHA-256 of its
/// SPKI-encoded key.
String reactServerId(List<int> spkiKey) => sha256.convert(spkiKey).toString();

/// Issues challenge nonces and checks the signatures React servers answer with.
/// They sign the 32 raw bytes of the nonce.
class ReactVerifier {
  final Random _random = Random.secure();

  /// 32 random bytes in base64url without padding.
  String issueNonce() => encodeBase64Url(
    List<int>.generate(32, (int index) => _random.nextInt(256)),
  );

  /// The server id of [pubKey] when [signature] is its signature of [nonce],
  /// else null. All three are base64url.
  Future<String?> verify({
    required String nonce,
    required String pubKey,
    required String signature,
  }) async {
    final List<int>? signed = decodeBase64Url(nonce);
    final List<int>? spki = decodeBase64Url(pubKey);
    final List<int>? signatureBytes = decodeBase64Url(signature);
    if (signed == null || signed.length != 32) return null;
    if (signatureBytes == null || signatureBytes.length != 64) return null;
    if (spki == null || spki.length != ed25519SpkiPrefix.length + 32) {
      return null;
    }
    for (int index = 0; index < ed25519SpkiPrefix.length; index++) {
      if (spki[index] != ed25519SpkiPrefix[index]) return null;
    }
    final bool valid = await Ed25519().verify(
      signed,
      signature: Signature(
        signatureBytes,
        publicKey: SimplePublicKey(
          spki.sublist(ed25519SpkiPrefix.length),
          type: KeyPairType.ed25519,
        ),
      ),
    );
    return valid ? reactServerId(spki) : null;
  }
}
