import 'dart:convert';

import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

void main() {
  group('ReactFrame', () {
    test('round-trips all fields through encode/decode', () {
      const ReactFrame original = ReactFrame(
        type: ReactFrameType.route,
        serverId: 's1',
        requestId: 'r1',
        payload: <String, Object?>{'method': 'GET'},
      );

      final String encoded = original.encode();
      final ReactFrame? decoded = ReactFrame.decode(encoded);

      expect(decoded, isNotNull);
      expect(decoded!.type, equals(ReactFrameType.route));
      expect(decoded.serverId, equals('s1'));
      expect(decoded.requestId, equals('r1'));
      expect(decoded.payload, equals(<String, Object?>{'method': 'GET'}));
    });

    test('decode returns null for non-JSON input', () {
      expect(ReactFrame.decode('not json'), isNull);
    });

    test('decode returns null when type key is missing', () {
      final String json = jsonEncode(<String, Object?>{'serverId': 'x'});
      expect(ReactFrame.decode(json), isNull);
    });

    test('decode returns null when type is empty string', () {
      final String json = jsonEncode(<String, Object?>{
        'type': '',
        'serverId': 'x',
      });
      expect(ReactFrame.decode(json), isNull);
    });

    test('toJson omits null optional keys', () {
      const ReactFrame frame = ReactFrame(type: ReactFrameType.data);
      final Map<String, Object?> json = frame.toJson();

      expect(json.containsKey('serverId'), isFalse);
      expect(json.containsKey('requestId'), isFalse);
      expect(json.containsKey('payload'), isFalse);
    });

    test('toJson includes type', () {
      const ReactFrame frame = ReactFrame(type: ReactFrameType.register);
      final Map<String, Object?> json = frame.toJson();
      expect(json['type'], equals(ReactFrameType.register));
    });

    test('fromJson reconstructs all fields', () {
      final Map<String, Object?> json = <String, Object?>{
        'type': 'data',
        'serverId': 'sv',
        'requestId': 'rq',
        'payload': <String, Object?>{'k': 'v'},
      };
      final ReactFrame frame = ReactFrame.fromJson(json);
      expect(frame.type, equals('data'));
      expect(frame.serverId, equals('sv'));
      expect(frame.requestId, equals('rq'));
      expect(frame.payload, equals(<String, Object?>{'k': 'v'}));
    });

    test('decode returns null when payload is wrong type (not a map)', () {
      expect(
        ReactFrame.decode('{"type":"route","payload":"not-a-map"}'),
        isNull,
      );
    });

    test('decode returns null when serverId is wrong type (not a string)', () {
      expect(ReactFrame.decode('{"type":"route","serverId":42}'), isNull);
    });

    test('decode returns null when requestId is wrong type (not a string)', () {
      expect(ReactFrame.decode('{"type":"route","requestId":true}'), isNull);
    });

    test('decode rejects unknown top-level fields', () {
      expect(ReactFrame.decode('{"type":"route","unexpected":true}'), isNull);
    });

    test('toJson writes a top-level online flag when set', () {
      const ReactFrame frame = ReactFrame(
        type: ReactFrameType.status,
        serverId: 'S1',
        online: true,
        payload: <String, Object?>{'online': true},
      );
      expect(
        frame.encode(),
        '{"type":"status","serverId":"S1","online":true,"payload":{"online":true}}',
      );
      expect(
        const ReactFrame(type: ReactFrameType.data)
            .toJson()
            .containsKey('online'),
        isFalse,
      );
    });

    test('decode accepts a boolean online flag and rejects other types', () {
      final ReactFrame? decoded = ReactFrame.decode(
        '{"type":"status","serverId":"S1","online":false}',
      );
      expect(decoded?.online, isFalse);
      expect(ReactFrame.decode('{"type":"status","online":"yes"}'), isNull);
    });

    test('decode rejects empty and overlong identifiers', () {
      expect(ReactFrame.decode('{"type":"route","requestId":""}'), isNull);
      final String overlong = 'x' * (ReactFrame.maxRequestIdCharacters + 1);
      expect(
        ReactFrame.decode(
          jsonEncode(<String, Object?>{
            'type': ReactFrameType.route,
            'requestId': overlong,
          }),
        ),
        isNull,
      );
    });
  });
}
