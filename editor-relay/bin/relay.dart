import 'dart:async';
import 'dart:io';

import 'package:editor_relay/editor_relay.dart';

Future<void> main(List<String> args) async {
  final RelaySettings settings;
  try {
    settings = RelaySettings.fromEnvironment(Platform.environment);
  } on Object catch (error) {
    stderr.writeln('editor-relay: $error');
    exitCode = 64;
    return;
  }
  final RelayLog log = RelayLog(stdout.writeln);
  final RelayService service = RelayService(
    log: log,
    limits: settings.limits,
    reactLimits: settings.reactLimits,
    trustedProxyHops: settings.trustedProxyHops,
    allowedAppOrigins: settings.allowedAppOrigins,
    revision: settings.revision,
  );
  final RelayServer relay = await RelayServer.start(
    service,
    port: settings.port,
    address: settings.address,
  );
  final Uri? publicUrl = settings.publicUrl;
  final bool handsOver = publicUrl != null && settings.revision != null;
  if (handsOver) service.watchRevision(() => askRevision(publicUrl));
  log.started(
    relay.port,
    settings.allowedAppOrigins.length,
    handsOver: handsOver,
  );
  final Completer<void> shutdown = Completer<void>();
  void stop(ProcessSignal signal) {
    if (!shutdown.isCompleted) shutdown.complete();
  }

  final StreamSubscription<ProcessSignal> terminate = ProcessSignal.sigterm
      .watch()
      .listen(stop);
  final StreamSubscription<ProcessSignal> interrupt = ProcessSignal.sigint
      .watch()
      .listen(stop);
  await shutdown.future;
  await terminate.cancel();
  await interrupt.cancel();
  log.stopping();
  await relay.close();
  await stdout.flush();
  // Ping timers and broker timeouts would keep the isolate alive; every socket
  // has been told by now, so the process ends here.
  exit(0);
}
