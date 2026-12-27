import 'dart:convert';
import 'dart:io';

import 'package:editor_relay/src/relay_address.dart';

/// One HTTP request as the relay reads it.
final class RelayRequest {
  final String method;
  final String path;
  final String protocolVersion;

  /// Values by lower-case name, repeated headers joined with a comma.
  final Map<String, String> headers;

  /// The address at the other end of the socket.
  final String peer;

  /// Takes the socket away from the HTTP server.
  final Future<Socket> Function() detach;

  const RelayRequest({
    required this.method,
    required this.path,
    required this.headers,
    required this.peer,
    required this.detach,
    this.protocolVersion = '1.1',
  });

  factory RelayRequest.of(HttpRequest request) {
    final Map<String, String> headers = <String, String>{};
    request.headers.forEach((String name, List<String> values) {
      headers[name] = values.join(',');
    });
    return RelayRequest(
      method: request.method,
      path: request.uri.path,
      protocolVersion: request.protocolVersion,
      headers: headers,
      peer: request.connectionInfo?.remoteAddress.address ?? 'unknown',
      detach: () => request.response.detachSocket(writeHeaders: false),
    );
  }

  /// The caller's address: the `X-Forwarded-For` entry that the outermost of
  /// [trustedProxyHops] proxies appended, or [peer] when there is none.
  String clientAddress(int trustedProxyHops) =>
      forwardedAddress(headers['x-forwarded-for'], trustedProxyHops) ?? peer;

  /// The key of a WebSocket 13 upgrade, or null for any other request.
  String? get webSocketKey {
    final Iterable<String> connection = (headers['connection'] ?? '')
        .toLowerCase()
        .split(',')
        .map((String token) => token.trim());
    if (method != 'GET' ||
        protocolVersion != '1.1' ||
        headers['upgrade']?.toLowerCase() != 'websocket' ||
        headers['sec-websocket-version'] != '13' ||
        !connection.contains('upgrade')) {
      return null;
    }
    return headers['sec-websocket-key'];
  }
}

/// An answer to a plain request.
final class RelayReply {
  final int status;
  final ContentType type;
  final String body;

  RelayReply.json(this.status, Map<String, Object?> content)
    : type = ContentType.json,
      body = jsonEncode(content);

  RelayReply.text(this.status, this.body) : type = ContentType.text;

  RelayReply.refused(int status, String message)
    : this.json(status, <String, Object?>{'error': message});
}
