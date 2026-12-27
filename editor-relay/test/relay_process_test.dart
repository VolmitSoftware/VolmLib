@Tags(<String>['socket'])
@Timeout(Duration(minutes: 3))
library;

import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:test/test.dart';

import 'react_cases.dart';
import 'relay_harness.dart';
import 'support.dart';

/// The relay as deployed: the compiled `bin/relay.dart` in its own process,
/// stopped by a signal the way Cloud Run or a service manager stops it.
void main() {
  late Directory folder;
  late String program;

  setUpAll(() async {
    folder = await Directory.systemTemp.createTemp('editor-relay-');
    program = '${folder.path}/editor-relay';
    final ProcessResult compiled = await Process.run(
      Platform.resolvedExecutable,
      <String>['compile', 'exe', 'bin/relay.dart', '-o', program],
    );
    expect(compiled.exitCode, 0, reason: '${compiled.stderr}');
  });

  tearDownAll(() => folder.delete(recursive: true));

  for (final ProcessSignal signal in <ProcessSignal>[
    ProcessSignal.sigterm,
    ProcessSignal.sigint,
  ]) {
    test('should say goodbye to all and exit on $signal', () async {
      final ServerSocket probe = await ServerSocket.bind('127.0.0.1', 0);
      final int port = probe.port;
      await probe.close();
      final Process relay = await Process.start(
        program,
        <String>[],
        environment: <String, String>{
          'PORT': '$port',
          'BIND_ADDRESS': '127.0.0.1',
          'TRUSTED_PROXY_HOPS': '0',
          'K_REVISION': 'relay-00001-abc',
          'PUBLIC_URL': 'http://127.0.0.1:$port',
        },
      );
      addTearDown(() => relay.kill(ProcessSignal.sigkill));
      final StringBuffer log = StringBuffer();
      final Completer<void> listening = Completer<void>();
      final Future<void> read = relay.stdout.transform(utf8.decoder).forEach((
        String text,
      ) {
        log.write(text);
        if (log.toString().contains('handover on\n') &&
            !listening.isCompleted) {
          listening.complete();
        }
      });
      final Future<String> errors = utf8.decodeStream(relay.stderr);
      await listening.future.timeout(const Duration(seconds: 30));

      Future<Peer> connect(String path, {String? origin}) async => Peer(
        await WebSocket.connect(
          'ws://127.0.0.1:$port$path',
          headers: <String, Object>{'Origin': ?origin},
        ),
      );
      final TestServer identity = await TestServer.create();
      final Peer agent = await connect('/agent');
      await agent.register(identity);
      final Peer reactApp = await connect('/react/app', origin: reactPage);

      relay.kill(signal);
      expect(await relay.exitCode.timeout(const Duration(seconds: 10)), 0);
      expect(await agent.closed, WebSocketStatus.goingAway);
      expect(await reactApp.closed, 4012);
      expect(await errors, isEmpty);
      await read;
      expect(log.toString(), endsWith('editor-relay stopping\n'));
    });
  }
}
