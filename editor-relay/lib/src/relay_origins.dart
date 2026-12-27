/// The hosted pages: per product its own domain and the two Firebase Hosting
/// domains behind it.
const List<String> defaultAllowedAppOrigins = <String>[
  'https://gloss.volmitsoftware.com',
  'https://gloss-editor.web.app',
  'https://gloss-editor.firebaseapp.com',
  'https://animus.volmitsoftware.com',
  'https://animus-editor.web.app',
  'https://animus-editor.firebaseapp.com',
  'https://iris.volmitsoftware.com',
  'https://iris-dimension-studio.web.app',
  'https://iris-dimension-studio.firebaseapp.com',
  'https://react.volmitsoftware.com',
  'https://react-web-plugin.web.app',
  'https://react-web-plugin.firebaseapp.com',
];

/// Exact `scheme://host[:port]` origins, lower-cased. Throws [ArgumentError]
/// for anything else, including wildcards and paths.
Set<String> normalizeOrigins(Iterable<String> origins) {
  final Set<String> normalized = <String>{
    for (final String raw in origins)
      if (raw.trim().isNotEmpty)
        normalizeOrigin(raw) ??
            (throw ArgumentError.value(raw, 'allowedAppOrigins')),
  };
  if (normalized.isEmpty) {
    throw ArgumentError.value(origins, 'allowedAppOrigins', 'is empty');
  }
  return Set<String>.unmodifiable(normalized);
}

/// [raw] as `scheme://host[:port]` in lower case, or null when it is anything
/// else than an http or https origin.
String? normalizeOrigin(String raw) {
  final Uri? uri = Uri.tryParse(raw.trim());
  if (uri == null ||
      !uri.hasAuthority ||
      uri.host.isEmpty ||
      uri.host.contains('*') ||
      (uri.scheme != 'https' && uri.scheme != 'http') ||
      uri.userInfo.isNotEmpty ||
      (uri.path.isNotEmpty && uri.path != '/') ||
      uri.hasQuery ||
      uri.hasFragment) {
    return null;
  }
  return '${uri.scheme}://${uri.authority}'.toLowerCase();
}
