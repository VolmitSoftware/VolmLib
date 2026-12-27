import 'package:editor_relay/editor_relay.dart';
import 'package:test/test.dart';

RelaySettings _read([
  Map<String, String> environment = const <String, String>{},
]) => RelaySettings.fromEnvironment(environment);

void main() {
  test('should default to the hosted pages of all four products', () {
    final RelaySettings settings = _read();
    expect(settings.port, 8080);
    expect(settings.address, '0.0.0.0');
    expect(settings.allowedAppOrigins, <String>[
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
    ]);
    expect(settings.limits.maxFrameBytes, 1024 * 1024);
    expect(settings.limits.requestTimeout, const Duration(seconds: 10));
    expect(settings.limits.maxAgentConnectionsPerAddress, 128);
    expect(settings.limits.maxAppConnectionsPerAddress, 64);
    expect(settings.limits.maxQueuedBytes, 16 * 1024 * 1024);
    expect(settings.limits.maxQueuedBytesTotal, 128 * 1024 * 1024);
    expect(settings.trustedProxyHops, 1, reason: 'Cloud Run adds one hop');
    expect(settings.publicUrl, isNull);
    expect(settings.revision, isNull);
  });

  test('should keep React\'s own rates and room for its network pages', () {
    final RelayLimits react = _read().reactLimits;
    expect(react.maxAppMessagesPerWindow, 240);
    expect(react.maxAgentMessagesPerWindow, 5000);
    expect(react.maxAppConnectionsPerAddress, 256);
    expect(react.maxAppsPerServer, 1024);
    expect(react.maxAppsPerAddressPerServer, 256);
    expect(react.maxAppsSigningInPerServer, 64);
    expect(react.maxAppsSigningInPerAddressPerServer, 32);
    expect(react.maxFrameBytes, 1024 * 1024);
  });

  test('should read exact origins and limits from the environment', () {
    final RelaySettings settings = _read(<String, String>{
      'PORT': '9000',
      'ALLOWED_APP_ORIGINS':
          'https://Gloss-Editor.web.app, http://127.0.0.1:8098',
      'MAX_PENDING_PER_APP': '8',
      'MAX_QUEUED_BYTES': '2097152',
      'MAX_QUEUED_BYTES_TOTAL': '8388608',
      'REQUEST_TIMEOUT_SECONDS': '20',
      'MAX_SERVER_CONNECTIONS_PER_ADDRESS': '3',
      'MAX_APP_CONNECTIONS_PER_ADDRESS': '5',
      'MAX_APPS_PER_ADDRESS_PER_SERVER': '2',
      'MAX_APPS_SIGNING_IN_PER_SERVER': '12',
      'MAX_APPS_SIGNING_IN_PER_ADDRESS_PER_SERVER': '3',
      'SIGN_IN_TIMEOUT_SECONDS': '45',
      'TRUSTED_PROXY_HOPS': '0',
    });
    expect(settings.trustedProxyHops, 0);
    expect(settings.port, 9000);
    expect(settings.allowedAppOrigins, <String>[
      'https://gloss-editor.web.app',
      'http://127.0.0.1:8098',
    ]);
    final RelayLimits limits = settings.limits;
    expect(limits.maxPendingPerApp, 8);
    expect(limits.maxQueuedBytes, 2097152);
    expect(limits.maxQueuedBytesTotal, 8388608);
    expect(limits.requestTimeout, const Duration(seconds: 20));
    expect(limits.maxAgentConnectionsPerAddress, 3);
    expect(limits.maxAppConnectionsPerAddress, 5);
    expect(limits.maxAppsPerAddressPerServer, 2);
    expect(limits.maxAppsSigningInPerServer, 12);
    expect(limits.maxAppsSigningInPerAddressPerServer, 3);
    expect(limits.signInTimeout, const Duration(seconds: 45));
  });

  test('should share timeouts with React but not its own seven limits', () {
    final RelaySettings settings = _read(<String, String>{
      'REQUEST_TIMEOUT_SECONDS': '20',
      'MAX_FRAME_BYTES': '2097152',
      'MAX_APPS_PER_SERVER': '7',
      'MAX_APP_MESSAGES_PER_SECOND': '11',
      'REACT_MAX_APP_MESSAGES_PER_SECOND': '12',
      'REACT_MAX_AGENT_MESSAGES_PER_SECOND': '13',
      'MAX_APP_CONNECTIONS_PER_ADDRESS': '8',
      'REACT_MAX_APP_CONNECTIONS_PER_ADDRESS': '18',
      'REACT_MAX_APPS_PER_SERVER': '14',
      'REACT_MAX_APPS_PER_ADDRESS_PER_SERVER': '15',
      'REACT_MAX_APPS_SIGNING_IN_PER_SERVER': '16',
      'REACT_MAX_APPS_SIGNING_IN_PER_ADDRESS_PER_SERVER': '17',
    });
    final RelayLimits react = settings.reactLimits;
    expect(react.requestTimeout, const Duration(seconds: 20));
    expect(react.maxFrameBytes, 2097152);
    expect(react.maxAppMessagesPerWindow, 12);
    expect(react.maxAgentMessagesPerWindow, 13);
    expect(react.maxAppConnectionsPerAddress, 18);
    expect(settings.limits.maxAppConnectionsPerAddress, 8);
    expect(react.maxAppsPerServer, 14);
    expect(react.maxAppsPerAddressPerServer, 15);
    expect(react.maxAppsSigningInPerServer, 16);
    expect(react.maxAppsSigningInPerAddressPerServer, 17);
    expect(settings.limits.maxAppsPerServer, 7);
    expect(settings.limits.maxAppMessagesPerWindow, 11);
  });

  test('should refuse wildcard, path and malformed origins', () {
    for (final String origin in <String>[
      '*',
      'https://*.web.app',
      'https://a.example/path',
      'ftp://a.example',
      'a.example',
    ]) {
      expect(
        () => _read(<String, String>{'ALLOWED_APP_ORIGINS': origin}),
        throwsArgumentError,
        reason: origin,
      );
    }
  });

  test('should read where it is reached and which revision it is', () {
    final RelaySettings settings = _read(<String, String>{
      'PUBLIC_URL': 'https://relay.example.run.app/',
      'K_REVISION': 'relay-00001-abc',
    });
    expect(settings.publicUrl, Uri.parse('https://relay.example.run.app'));
    expect(settings.revision, 'relay-00001-abc');
    for (final String url in <String>[
      'relay.example.run.app',
      'wss://relay.example.run.app',
      'https://relay.example.run.app/react',
      'https://relay.example.run.app?a=b',
    ]) {
      expect(
        () => _read(<String, String>{'PUBLIC_URL': url}),
        throwsFormatException,
        reason: url,
      );
    }
  });

  test('should refuse limits outside their ranges', () {
    for (final MapEntry<String, String> bad in <String, String>{
      'MAX_FRAME_BYTES': '10',
      'REACT_MAX_APPS_PER_SERVER': '0',
      'PORT': 'x',
    }.entries) {
      expect(
        () => _read(<String, String>{bad.key: bad.value}),
        throwsFormatException,
        reason: bad.key,
      );
    }
  });

  test('should name the bad variable without its value', () {
    expect(
      () => _read(<String, String>{'MAX_SERVERS': 'secret'}),
      throwsA(
        isA<FormatException>().having(
          (FormatException error) => error.message,
          'message',
          allOf(contains('MAX_SERVERS'), isNot(contains('secret'))),
        ),
      ),
    );
  });

  test('should refuse bounds a running relay could not hold', () {
    expect(const RelayLimits().validate, returnsNormally);
    expect(RelayLimits.react.validate, returnsNormally);
    for (final RelayLimits limits in <RelayLimits>[
      const RelayLimits(maxFrameBytes: 1023),
      const RelayLimits(maxPendingPerApp: 10, maxPendingGlobal: 9),
      const RelayLimits(maxFrameBytes: 4096, maxQueuedBytes: 4095),
      const RelayLimits(maxQueuedBytes: 8 << 20, maxQueuedBytesTotal: 15 << 20),
      const RelayLimits(pingInterval: Duration.zero),
      const RelayLimits(messageRateWindow: Duration(minutes: 2)),
    ]) {
      expect(limits.validate, throwsArgumentError);
    }
  });
}
