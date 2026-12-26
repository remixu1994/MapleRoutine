import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'mcp_protocol.dart';

const practiceTools = {
  'open_app',
  'device_status',
  'get_ui_tree',
  'screenshot',
  'tap',
  'swipe',
  'back',
};

/// A separate Streamable HTTP client. Only communicates with the ephemeral
/// phone-local listener. Never receives the user's remote pairing token.
class PracticeCheck {
  PracticeCheck(int port, String ca, this._secret)
    : _uri = Uri.https('127.0.0.1:$port', '/mcp'),
      _client = HttpClient(
        context: SecurityContext(withTrustedRoots: false)
          ..setTrustedCertificatesBytes(utf8.encode(ca)),
      ) {
    _client.findProxy = (_) => 'DIRECT';
  }
  final Uri _uri;
  final HttpClient _client;
  final String _secret;
  int _id = 0;
  String stage = '握手';
  String _lastImage = '';

  Future<Json> _rpc(String method, [Json params = const {}]) async {
    final notify = method == 'notifications/initialized';
    final request = await _client.postUrl(_uri);
    request.followRedirects = false;
    request.headers.contentType = ContentType.json;
    request.headers.set('Authorization', 'Bearer $_secret');
    request.headers.set('Accept', 'application/json, text/event-stream');
    if (method != 'initialize') {
      request.headers.set('MCP-Protocol-Version', '2025-11-25');
    }
    request.write(
      jsonEncode({
        'jsonrpc': '2.0',
        'method': method,
        'params': params,
        if (!notify) 'id': ++_id,
      }),
    );
    final response = await request.close();
    final data = await response.transform(utf8.decoder).join();
    if (notify && response.statusCode == 202) return {};
    if (response.statusCode != 200) {
      throw StateError('HTTP ${response.statusCode}');
    }
    final reply = jsonDecode(data);
    if (reply['id'] != _id || reply['result'] is! Json) {
      throw StateError('协议响应异常');
    }
    return reply['result'];
  }

  Future<Json> _call(String name, [Json args = const {}]) async {
    final reply = await _rpc('tools/call', {'name': name, 'arguments': args});
    final content = reply['content'] as List;
    if (reply['isError'] == true) {
      throw StateError('$name · ${content.first["text"]}');
    }
    final result = jsonDecode(content.first['text']) as Json;
    if (name == 'screenshot') {
      final data = content[1]['data'] as String;
      final bytes = base64Decode(data);
      final header = ByteData.sublistView(bytes);
      if (content[1]['mimeType'] != 'image/png' ||
          header.getUint32(0) != 0x89504e47 ||
          header.getUint32(16) != result['width'] ||
          header.getUint32(20) != result['height'] ||
          result['scene'] != 'practice' ||
          data == _lastImage) {
        throw StateError('练习页截图异常或未变化');
      }
      _lastImage = data;
    }
    return result;
  }

  Future<({Json tree, Json frame, int taps, int percent})> _observe() async {
    final status = await _call('device_status');
    if (status['foreground'] != 'practice') throw StateError('练习页不在前台');
    final tree = await _call('get_ui_tree');
    final labels = (tree['labels'] as List).join(' ');
    final count = RegExp(r'点击\s*(\d+)\s*次').firstMatch(labels);
    final slider = RegExp(r'(\d+)%').firstMatch(labels);
    if (tree['scene'] != 'practice' ||
        !labels.contains('点我一次') ||
        count == null ||
        slider == null) {
      throw StateError('未识别到练习控件');
    }
    final frame = await _call('screenshot');
    return (
      tree: tree,
      frame: frame,
      taps: int.parse(count[1]!),
      percent: int.parse(slider[1]!),
    );
  }

  Future<void> _act(String name, Json frame, Json args) async {
    final result = await _call(name, {'frame_id': frame['frame_id'], ...args});
    if (result['performed'] != true) throw StateError('系统取消了手势');
    await Future<void>.delayed(const Duration(milliseconds: 900));
  }

  Future<String> run() async {
    try {
      return await _run().timeout(const Duration(seconds: 38));
    } finally {
      _client.close(force: true);
      _lastImage = '';
    }
  }

  Future<String> _run() async {
    final hello = await _rpc('initialize', {
      'protocolVersion': '2025-11-25',
      'capabilities': {},
      'clientInfo': {'name': 'maple-practice-check', 'version': '1'},
    });
    if (hello['serverInfo']['name'] != 'maple-phone' ||
        hello['protocolVersion'] != '2025-11-25') {
      throw StateError('握手失败');
    }
    await _rpc('notifications/initialized');
    stage = '发现工具';
    final tools = ((await _rpc('tools/list'))['tools'] as List)
        .map((t) => t['name'])
        .toSet();
    if (!tools.containsAll(practiceTools) ||
        tools.length != practiceTools.length) {
      throw StateError('练习工具不匹配');
    }
    stage = '打开练习页';
    final state = await _call('device_status');
    if (state['control'] != true ||
        state['accessibility'] != true ||
        state['daily'] == 'running' ||
        state['star'] == true) {
      throw StateError('请开启日常调度无障碍服务并停止其他脚本');
    }
    await _call('open_app', {'app': 'practice'});
    await Future<void>.delayed(const Duration(milliseconds: 1500));
    stage = '截图与识别';
    final first = await _observe();
    if (first.taps != 0 || first.percent != 20) throw StateError('练习页初始状态异常');
    stage = '验证点击';
    await _act('tap', first.frame, {
      'x': (first.tree['button_x'] * first.frame['width']).round(),
      'y': (first.tree['button_y'] * first.frame['height']).round(),
    });
    final next = await _observe();
    if (next.taps != 1 || next.percent != 20) {
      throw StateError('点击次数没有从 0 变为 1');
    }
    stage = '验证滑动';
    final y = (next.tree['slider_y'] * next.frame['height']).round();
    await _act('swipe', next.frame, {
      'x1': (next.tree['slider_start'] * next.frame['width']).round(),
      'y1': y,
      'x2': (next.tree['slider_end'] * next.frame['width']).round(),
      'y2': y,
      'duration_ms': 650,
    });
    final last = await _observe();
    if (last.taps != 1 || last.percent < 70 || last.percent > 90) {
      throw StateError('滑块未到目标位置');
    }
    stage = '返回助手';
    await _act('back', last.frame, {});
    if ((await _call('device_status'))['foreground'] != 'private') {
      throw StateError('未确认返回助手');
    }
    return '自测通过 · 3 张截图 · 点击 0 → 1 次 · 滑块 20% → ${last.percent}% · 已返回助手';
  }
}
