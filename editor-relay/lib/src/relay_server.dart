import 'dart:async';
import 'dart:io';

import 'package:editor_relay/src/relay_request.dart';
import 'package:editor_relay/src/relay_service.dart';

/// A [RelayService] behind an HTTP listener.
final class RelayServer {
  final RelayService service;
  final HttpServer _http;
  late final Timer _reporting;

  /// Takes the requests of [_http].
  RelayServer(this.service, this._http) {
    // dart:io reports some socket faults only to the zone.
    runZonedGuarded(() {
      _http.listen((HttpRequest request) => unawaited(_answer(request)));
      _reporting = Timer.periodic(
        const Duration(minutes: 1),
        (Timer _) => service.report(),
      );
    }, (Object error, StackTrace _) => service.log.failed(error));
  }

  static Future<RelayServer> start(
    RelayService service, {
    required int port,
    String address = '0.0.0.0',
  }) async => RelayServer(service, await HttpServer.bind(address, port));

  int get port => _http.port;

  /// Stops listening, then ends every connection. Upgraded sockets have left
  /// the HTTP server, so closing the listener alone would leave them open.
  Future<void> close({Duration grace = const Duration(seconds: 2)}) async {
    _reporting.cancel();
    await _http.close(force: true);
    await service.close(grace: grace);
  }

  Future<void> _answer(HttpRequest request) async {
    final RelayReply? reply = await service.handle(RelayRequest.of(request));
    if (reply == null) return;
    request.response
      ..statusCode = reply.status
      ..headers.contentType = reply.type
      ..headers.set(HttpHeaders.cacheControlHeader, 'no-store')
      ..write(reply.body);
    await request.response.close();
  }
}
