import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'mcp_protocol.dart';
import 'practice_check.dart';

const _native = MethodChannel('maple/mcp');
const _daily = MethodChannel('maple/star');
final _link = _Link();

class _Link extends ChangeNotifier {
  _Link() {
    _native.setMethodCallHandler((call) async {
      if (call.method == 'closed') await close();
    });
  }
  PhoneEndpoint? server;
  bool control = false;
  bool previewEnabled = false;
  String url = '', audit = '', token = '', ca = '';
  bool get active => server != null;
  Future<void> close() async {
    final old = server;
    server = null;
    token = ca = url = audit = '';
    control = false;
    previewEnabled = false;
    notifyListeners();
    await old?.stop();
  }

  // Only loopback, ephemeral port, no Android method dispatch or screen access.
  Future<void> diagnostics() async {
    const host = '127.0.0.1';
    final pair = (await _native.invokeMapMethod<String, String>('identity', {
      'ip': host,
    }))!;
    final tls = SecurityContext(withTrustedRoots: false)
      ..useCertificateChainBytes(utf8.encode(pair['cert']!))
      ..usePrivateKeyBytes(utf8.encode(pair['key']!));
    final socket = PhoneEndpoint();
    final stub = McpProtocol(
      (_, _) async => throw StateError('Self-test only'),
    );
    try {
      await socket.start(host, 0, tls, pair['token']!, stub);
      await _probe(
        'https://$host:${socket.port}/mcp',
        pair['token']!,
        pair['ca']!,
      );
    } finally {
      await socket.stop();
    }
  }

  Future<String> practice() async {
    const host = '127.0.0.1';
    final pair = (await _native.invokeMapMethod<String, String>('identity', {
      'ip': host,
    }))!;
    final tls = SecurityContext(withTrustedRoots: false)
      ..useCertificateChainBytes(utf8.encode(pair['cert']!))
      ..usePrivateKeyBytes(utf8.encode(pair['key']!));
    final random = Random.secure();
    final secret = base64Url.encode(
      List.generate(32, (_) => random.nextInt(256)),
    );
    final socket = PhoneEndpoint();
    final session = await _native.invokeMethod<int>('startPractice');
    PracticeCheck? check;
    try {
      final protocol = McpProtocol(
        (name, args) async {
          if (name == 'open_app' && args['app'] != 'practice') {
            throw StateError('仅限练习页');
          }
          return _tool(session, name, args);
        },
        control: true,
        allowed: practiceTools,
      );
      await socket.start(host, 0, tls, secret, protocol);
      check = PracticeCheck(socket.port, pair['ca']!, secret);
      return await check.run();
    } on StateError catch (e) {
      return '自测失败 · ${check?.stage ?? "启动"} · ${e.message}';
    } catch (e) {
      return '自测失败 · ${check?.stage ?? "启动"} · ${e.runtimeType}';
    } finally {
      await socket.stop();
      await _native.invokeMethod('stop');
    }
  }

  Future<Json> _tool(int? session, String name, Json args) async {
    try {
      final response = (await _native.invokeMapMethod<String, dynamic>('tool', {
        'name': name,
        'arguments': args,
        'session': session,
      }))!;
      if (name == 'get_execution_history') {
        return jsonDecode(response['report']) as Json;
      }
      return response;
    } on PlatformException catch (e) {
      throw StateError(e.message ?? 'Check phone');
    }
  }

  Future<void> start(String ip, bool allow, bool preview) async {
    final pair = (await _native.invokeMapMethod<String, String>('identity', {
      'ip': ip,
    }))!;
    final tls = SecurityContext(withTrustedRoots: false)
      ..useCertificateChainBytes(utf8.encode(pair['cert']!))
      ..usePrivateKeyBytes(utf8.encode(pair['key']!));
    final socket = PhoneEndpoint(
      onHeartbeat: () {
        unawaited(_native.invokeMethod<void>('heartbeat'));
      },
    );
    final key = pair['token']!;
    final authority = pair['ca']!;
    final id = await _native.invokeMethod<int>('start', {
      'ip': ip,
      'control': allow,
      'preview': preview,
    });
    try {
      final protocol = McpProtocol(
        (name, args) async {
          if (server != socket) throw StateError('Session closed');
          return _tool(id, name, args);
        },
        control: allow,
        audit: (name, ok) {
          if (server != socket) return;
          audit = '$name · ${ok ? "成功" : "未执行"}';
          notifyListeners();
        },
      );
      server = socket;
      await socket.start(ip, 8765, tls, key, protocol);
      final endpoint = 'https://$ip:8765/mcp';
      await _probe(endpoint, key, authority);
      if (server != socket) throw StateError('连接已关闭');
      url = endpoint;
      token = key;
      ca = authority;
      control = allow;
      previewEnabled = preview;
      notifyListeners();
    } catch (_) {
      await socket.stop();
      await _native.invokeMethod('stop');
      await close();
      rethrow;
    }
  }

  // Exercise TLS and MCP locally before showing a usable address.
  Future<void> _probe(String endpoint, String secret, String authority) async {
    final client = HttpClient(
      context: SecurityContext(withTrustedRoots: false)
        ..setTrustedCertificatesBytes(utf8.encode(authority)),
    )..findProxy = (_) => 'DIRECT';
    try {
      final request = await client
          .postUrl(Uri.parse(endpoint))
          .timeout(const Duration(seconds: 6));
      request.headers.contentType = ContentType.json;
      request.headers.set('Authorization', 'Bearer $secret');
      request.write(
        jsonEncode({
          'jsonrpc': '2.0',
          'method': 'initialize',
          'id': 1,
          'params': {
            'protocolVersion': '2025-06-18',
            'capabilities': {},
            'clientInfo': {'name': 'phone-check', 'version': '1'},
          },
        }),
      );
      final response = await request.close().timeout(
        const Duration(seconds: 6),
      );
      final body = jsonDecode(await response.transform(utf8.decoder).join());
      if (body['result']?['serverInfo']?['name'] != 'maple-phone') {
        throw StateError('MCP 自检未通过');
      }
    } finally {
      client.close(force: true);
    }
  }
}

class McpPage extends StatefulWidget {
  const McpPage({super.key, this.onDeviceTest});
  final ValueChanged<String>? onDeviceTest;
  @override
  State<McpPage> createState() => _McpPageState();
}

class _McpPageState extends State<McpPage> with WidgetsBindingObserver {
  Json info = {};
  bool allow = true, busy = false, preview = false;
  String issue = '';
  String diagnostics = '';
  String report = '';
  late final Timer timer;
  String get ip => info['ip'] ?? '';
  bool get ready => ip.isNotEmpty && info['notify'] == true;
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _link.addListener(changed);
    refresh();
    if (!_link.active) unawaited(testLoopback());
    timer = Timer.periodic(const Duration(seconds: 8), (_) => refresh());
    if (widget.onDeviceTest != null) unawaited(deviceTest());
  }

  Future<void> deviceTest() async {
    await Future<void>.delayed(const Duration(seconds: 3));
    if (!mounted ||
        _link.active ||
        busy ||
        ModalRoute.of(context)?.isCurrent != true) {
      return;
    }
    final callback = widget.onDeviceTest!;
    await practice();
    callback(issue.isEmpty ? report : issue);
  }

  Future<void> practice() => run(() async {
    report = '正在练习页验证截图、点击和滑动…';
    report = await _link.practice();
  });

  Future<void> testLoopback() async {
    try {
      await _link.diagnostics();
      diagnostics = '本机 HTTPS 自检通过';
    } catch (e) {
      diagnostics =
          '本机自检失败 · ${e is PlatformException ? e.code : e.runtimeType}';
    }
    if (mounted) setState(() {});
  }

  void changed() {
    if (mounted) {
      setState(() {});
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) refresh();
  }

  Future<void> refresh() async {
    try {
      final current = await _native.invokeMapMethod<String, dynamic>('info');
      if (mounted) setState(() => info = current ?? {});
    } on PlatformException catch (_) {
      if (mounted) setState(() => issue = '无法读取手机状态');
    } on MissingPluginException {
      timer.cancel();
      if (mounted) setState(() => issue = '助手页面已关闭，请重新进入');
    }
  }

  @override
  void dispose() {
    timer.cancel();
    WidgetsBinding.instance.removeObserver(this);
    _link.removeListener(changed);
    super.dispose();
  }

  Future<void> run(Future<void> Function() action) async {
    if (busy) return;
    setState(() {
      busy = true;
      issue = '';
    });
    try {
      await action();
    } on PlatformException catch (e) {
      issue = e.message ?? '请检查权限';
    } on SocketException catch (_) {
      issue = '连接失败，请检查 Wi-Fi 和端口 8765';
    } on TlsException catch (_) {
      issue = 'HTTPS 自检失败，请核对系统时间和证书';
    } catch (_) {
      issue = '启动失败，请检查网络与权限后重试';
    } finally {
      await refresh();
      if (mounted) setState(() => busy = false);
    }
  }

  void message(String text) {
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
    }
  }

  Widget copy(String label, String value) => OutlinedButton.icon(
    onPressed: () async {
      if (label == '令牌') {
        await _native.invokeMethod('copyToken');
      } else {
        await Clipboard.setData(ClipboardData(text: value));
      }
      message('已复制$label');
    },
    icon: const Icon(Icons.copy_rounded, size: 17),
    label: Text(label),
  );
  Widget permission(String label, bool ok, String op) => ListTile(
    contentPadding: EdgeInsets.zero,
    leading: Icon(
      ok ? Icons.check_circle : Icons.info_outline,
      color: ok ? Colors.tealAccent : Colors.amber,
    ),
    title: Text(label),
    trailing: TextButton(
      onPressed: () => run(() async {
        await _daily.invokeMethod('daily', {'op': op});
      }),
      child: Text(ok ? '管理' : '去开启'),
    ),
  );
  @override
  Widget build(BuildContext context) {
    final on = _link.active;
    final config =
        '''mcp_servers:
  maple:
    url: "${_link.url}"
    headers:
      Authorization: "Bearer \${MAPLE_MCP_TOKEN}"
    ssl_verify: "~/.hermes/maple-ca.pem"
''';
    return Scaffold(
      appBar: AppBar(title: const Text('Hermes  ·  MCP 连接')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 600),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(20, 12, 20, 36),
              children: [
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(18),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Text(
                          busy
                              ? '正在检查…'
                              : on
                              ? '${_link.control ? "允许操作" : "只读"}  ·  不限时'
                              : '已关闭',
                          style: Theme.of(context).textTheme.titleLarge,
                        ),
                        const SizedBox(height: 8),
                        SelectableText(
                          on
                              ? _link.url
                              : ip.isEmpty
                              ? '请连接可信的家庭 Wi-Fi'
                              : 'Wi-Fi  ·  $ip',
                        ),
                        if (!on && diagnostics.isNotEmpty) Text(diagnostics),
                        if (!on)
                          SwitchListTile(
                            contentPadding: EdgeInsets.zero,
                            title: const Text('允许 Hermes 操作手机'),
                            subtitle: const Text(
                              '可打开游戏、点击已识别的目标、运行日常脚本和操作练习页。',
                            ),
                            value: allow,
                            onChanged: busy
                                ? null
                                : (v) => setState(() => allow = v),
                          ),
                        SwitchListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text('未识别画面只读预览'),
                          subtitle: const Text(
                            '仅本次连接。允许 Hermes 查看游戏中未识别的加载页和弹窗，不能据此点击。遮挡可能遗漏个人信息，请避开敏感页面。',
                          ),
                          value: on ? _link.previewEnabled : preview,
                          onChanged: busy
                              ? null
                              : (v) {
                                  if (!on) {
                                    setState(() => preview = v);
                                    return;
                                  }
                                  run(() async {
                                    final enabled = await _native
                                        .invokeMethod<bool>('preview', {
                                          'enabled': v,
                                        });
                                    if (_link.active) {
                                      _link.previewEnabled = enabled == true;
                                    }
                                  });
                                },
                        ),
                        if (on && _link.url.isNotEmpty)
                          Text(
                            _link.audit.isEmpty
                                ? '本机 HTTPS 自检通过 · 等待 Hermes 调用'
                                : '最近调用  ${_link.audit}',
                          ),
                        const SizedBox(height: 14),
                        FilledButton(
                          onPressed: busy || (!on && !ready)
                              ? null
                              : () => run(() async {
                                  if (on) {
                                    await _native.invokeMethod('stop');
                                    await _link.close();
                                  } else {
                                    final selected = preview;
                                    setState(() => preview = false);
                                    await _link.start(ip, allow, selected);
                                  }
                                }),
                          child: Text(
                            on ? '立即断开' : '开启连接 · ${allow ? "允许操作" : "只读"}',
                          ),
                        ),
                        if (issue.isNotEmpty)
                          Text(
                            issue,
                            style: const TextStyle(color: Colors.amber),
                          ),
                      ],
                    ),
                  ),
                ),
                permission('连接通知与断开按钮', info['notify'] == true, 'notify'),
                permission('日常调度无障碍服务', info['service'] == true, 'service'),
                if (!on) ...[
                  OutlinedButton.icon(
                    onPressed:
                        busy ||
                            info['service'] != true ||
                            (info['sdk'] ?? 0) < 34
                        ? null
                        : practice,
                    icon: const Icon(Icons.fact_check_outlined),
                    label: const Text('模拟 Hermes 自测'),
                  ),
                  Text(
                    report.isEmpty ? '仅操作练习页。无需配对，不开放局域网连接。测试时请勿触屏。' : report,
                    style: TextStyle(
                      color: report.startsWith('自测通过')
                          ? Colors.tealAccent
                          : report.startsWith('自测失败')
                          ? Colors.amber
                          : null,
                    ),
                  ),
                  const SizedBox(height: 12),
                ],
                if ((info['sdk'] ?? 34) < 34)
                  const Text('窗口截图和手势需 Android 14 或更高版本。'),
                const Text(
                  '连接后可回桌面。开启日常调度无障碍服务后可从后台启动游戏。息屏暂停操作，解锁后恢复。Wi-Fi 地址变化或关闭助手会断开。只读模式可读取示范步骤、执行记录、练习页和已识别的游戏画面。内容可能交给 Hermes 配置的模型处理，遮挡不保证覆盖所有昵称。',
                ),
                const Divider(height: 30),
                if (on && _link.url.isNotEmpty) ...[
                  Text(
                    '连接 NAS',
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  const SizedBox(height: 8),
                  const Text(
                    '把证书存为 ~/.hermes/maple-ca.pem，令牌写入 ~/.hermes/.env 的 MAPLE_MCP_TOKEN。请通过私密渠道传输，使用后清空剪贴板。',
                  ),
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 8,
                    runSpacing: 6,
                    children: [
                      copy('CA 证书', _link.ca),
                      copy('令牌', _link.token),
                      copy('Hermes 配置', config),
                    ],
                  ),
                ] else
                  TextButton(
                    onPressed: busy || ip.isEmpty
                        ? null
                        : () => run(() async {
                            await _native.invokeMethod('identity', {
                              'ip': ip,
                              'reset': true,
                            });
                            message('旧令牌已失效，开启后请更新 Hermes 的 .env');
                          }),
                    child: const Text('更换令牌并使旧令牌失效'),
                  ),
                OutlinedButton.icon(
                  onPressed: () => _native.invokeMethod('practice'),
                  icon: const Icon(Icons.touch_app_outlined),
                  label: const Text('打开操作练习页'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
