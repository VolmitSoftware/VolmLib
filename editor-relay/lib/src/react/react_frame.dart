import 'dart:convert';

abstract final class ReactFrameType {
  static const String register = 'register';
  static const String subscribe = 'subscribe';
  static const String route = 'route';
  static const String data = 'data';
  static const String error = 'error';
  static const String challenge = 'challenge';
  static const String registered = 'registered';
  static const String status = 'status';
}

/// One frame between React's relay, servers and pages. Unknown fields are
/// refused.
final class ReactFrame {
  static const int maxTypeCharacters = 32;
  static const int maxServerIdCharacters = 128;
  static const int maxRequestIdCharacters = 128;

  final String type;
  final String? serverId;
  final String? requestId;
  final bool? online;
  final Map<String, Object?>? payload;

  const ReactFrame({
    required this.type,
    this.serverId,
    this.requestId,
    this.online,
    this.payload,
  });

  factory ReactFrame.fromJson(Map<String, Object?> json) {
    if (json.keys.any(
      (String key) => !const <String>{
        'type',
        'serverId',
        'requestId',
        'online',
        'payload',
      }.contains(key),
    )) {
      throw const FormatException('frame contains an unknown field');
    }
    final Object? typeRaw = json['type'];
    if (typeRaw is! String ||
        typeRaw.isEmpty ||
        typeRaw.length > maxTypeCharacters) {
      throw const FormatException('type must be a non-empty bounded string');
    }

    final Object? serverIdRaw = json['serverId'];
    if (serverIdRaw != null &&
        (serverIdRaw is! String ||
            serverIdRaw.isEmpty ||
            serverIdRaw.length > maxServerIdCharacters)) {
      throw const FormatException(
        'serverId must be a non-empty bounded string',
      );
    }

    final Object? requestIdRaw = json['requestId'];
    if (requestIdRaw != null &&
        (requestIdRaw is! String ||
            requestIdRaw.isEmpty ||
            requestIdRaw.length > maxRequestIdCharacters)) {
      throw const FormatException(
        'requestId must be a non-empty bounded string',
      );
    }

    final Object? onlineRaw = json['online'];
    if (onlineRaw != null && onlineRaw is! bool) {
      throw const FormatException('online must be a boolean');
    }

    final Object? payloadRaw = json['payload'];
    if (payloadRaw != null && payloadRaw is! Map<String, Object?>) {
      throw const FormatException('payload must be a map');
    }

    return ReactFrame(
      type: typeRaw,
      serverId: serverIdRaw as String?,
      requestId: requestIdRaw as String?,
      online: onlineRaw as bool?,
      payload: payloadRaw as Map<String, Object?>?,
    );
  }

  Map<String, Object?> toJson() {
    final Map<String, Object?> result = <String, Object?>{'type': type};
    if (serverId != null) {
      result['serverId'] = serverId;
    }
    if (requestId != null) {
      result['requestId'] = requestId;
    }
    if (online != null) {
      result['online'] = online;
    }
    if (payload != null) {
      result['payload'] = payload;
    }
    return result;
  }

  /// The frame in [text], or null when it is malformed.
  static ReactFrame? decode(String text) {
    try {
      final Object? raw = jsonDecode(text);
      return raw is Map<String, Object?> ? ReactFrame.fromJson(raw) : null;
    } on FormatException {
      return null;
    }
  }

  String encode() => jsonEncode(toJson());
}
