// dart tool/mcp_smoke.dart [path-to-openssl]
import 'dart:convert';
import 'dart:io';
import 'package:maple_event_helper/mcp_protocol.dart';

Future<void> main(List<String> args) async {
  final tmp = await Directory.systemTemp.createTemp('maple-test');
  final server = PhoneEndpoint();
  HttpClient? client;
  try {
    final cert = File('${tmp.path}/cert.pem');
    final key = File('${tmp.path}/key.pem');
    final made = await Process.run(args.isEmpty ? 'openssl' : args.first, [
      'req',
      '-x509',
      '-newkey',
      'ec',
      '-pkeyopt',
      'ec_paramgen_curve:prime256v1',
      '-nodes',
      '-days',
      '1',
      '-subj',
      '/CN=localhost',
      '-addext',
      'subjectAltName=IP:127.0.0.1',
      '-keyout',
      key.path,
      '-out',
      cert.path,
    ]);
    if (made.exitCode != 0) throw StateError(made.stderr.toString());
    final tls = SecurityContext()
      ..useCertificateChainBytes(cert.readAsBytesSync())
      ..usePrivateKeyBytes(key.readAsBytesSync());
    const secret = 'test-token-not-valid-outside-loopback';
    await server.start(
      '127.0.0.1',
      0,
      tls,
      secret,
      McpProtocol((n, a) async => {'ok': true}),
    );
    final http = client = HttpClient(
      context: SecurityContext()
        ..setTrustedCertificatesBytes(cert.readAsBytesSync()),
    )..findProxy = (_) => 'DIRECT';
    Future<void> check(
      int status, {
      String method = 'POST',
      String? origin,
      String path = '/mcp',
      String token = secret,
      String? version,
      String? data,
    }) async {
      stdout.writeln('Checking $method $path -> $status');
      final req = await http.openUrl(
        method,
        Uri.parse('https://127.0.0.1:${server.port}$path'),
      );
      req.headers.set('Authorization', 'Bearer $token');
      if (version != null) req.headers.set('MCP-Protocol-Version', version);
      if (origin != null) req.headers.set('Origin', origin);
      if (method == 'POST') {
        req.headers.contentType = ContentType.json;
        req.write(
          data ??
              jsonEncode({'jsonrpc': '2.0', 'id': 1, 'method': 'tools/list'}),
        );
      }
      final res = await req.close();
      final text = await res.transform(utf8.decoder).join();
      if (res.statusCode != status ||
          (status == 200 &&
              method == 'POST' &&
              !text.contains('device_status'))) {
        throw StateError('Expected $status, received ${res.statusCode} $text');
      }
    }

    await check(200);
    await check(200, method: 'HEAD');
    await check(405, method: 'GET');
    await check(401, token: 'bad');
    await check(403, origin: 'https://example.org');
    await check(404, path: '/admin');
    await check(400, version: 'old');
    await check(400, data: '{');
    await check(413, data: 'x' * 40000);
    await check(
      202,
      data: '{"jsonrpc":"2.0","method":"notifications/initialized"}',
    );
    stdout.writeln('10 loopback HTTPS checks passed');
  } finally {
    client?.close(force: true);
    await server.stop();
    await tmp.delete(recursive: true);
  }
}
