import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:maple_event_helper/mcp_protocol.dart';
import 'package:maple_event_helper/practice_check.dart';

Json rpc(String method, [Json params = const {}]) => {
  'jsonrpc': '2.0',
  'id': 2,
  'method': method,
  'params': params,
};
Json tool(String name, [Json args = const {}]) =>
    rpc('tools/call', {'name': name, 'arguments': args});

void main() {
  test(
    'world model is structured and named gestures use a closed schema',
    () async {
      final calls = <String>[];
      final api = McpProtocol((name, args) async {
        calls.add(name);
        return name == 'get_world_model'
            ? {'model': '{"version":1}'}
            : {'performed': true};
      }, control: true);
      final data = (await api.dispatch(
        tool('get_world_model'),
      ))!['result']['content'][0]['text'];
      expect(jsonDecode(data)['model']['version'], 1);
      for (final id in ['account.exit', 'settings.open', 'unknown']) {
        expect(
          (await api.dispatch(
            tool('click_button', {'frame_id': 'x', 'button_id': id}),
          ))!['error']['code'],
          -32602,
        );
      }
      await api.dispatch(
        tool('click_button', {'button_id': 'team.open', 'frame_id': 'x'}),
      );
      expect(calls, ['get_world_model', 'click_button']);
    },
  );
  test('history is read-only and restricted to known modules', () async {
    final requests = <Json>[];
    final api = McpProtocol((name, args) async {
      expect(name, 'get_execution_history');
      requests.add(args);
      return {'module': args['module'], 'events': []};
    });
    for (final module in ['guild', 'daily', 'practice', 'hermes']) {
      final reply = await api.dispatch(
        tool('get_execution_history', {'module': module}),
      );
      expect(
        jsonDecode(reply!['result']['content'][0]['text'])['module'],
        module,
      );
    }
    for (final args in <Json>[
      {},
      {'module': 'login'},
      {'module': 'guild', 'play': true},
    ]) {
      expect(
        (await api.dispatch(
          tool('get_execution_history', args),
        ))!['error']['code'],
        -32602,
      );
    }
    expect(requests.length, 4);
  });
  test('practice cannot launch daily tasks or use home', () async {
    final api = McpProtocol(
      (n, a) => throw AssertionError('unexpected call'),
      control: true,
      allowed: practiceTools,
    );
    final list =
        (await api.dispatch(rpc('tools/list')))!['result']['tools'] as List;
    expect(list.map((t) => t['name']).toSet(), practiceTools);
    for (final name in [
      'run_skill',
      'pause_skill',
      'stop_skill',
      'home',
      'get_execution_history',
    ]) {
      expect((await api.dispatch(tool(name)))!['error']['code'], -32602);
    }
  });
  test('Hermes negotiation and read only capability isolation', () async {
    final api = McpProtocol(
      (n, a) => throw AssertionError('unexpected device action'),
    );
    for (final v in ['2025-06-18', '2025-11-25', '2025-03-26']) {
      expect(
        (await api.dispatch(
          rpc('initialize', {'protocolVersion': v}),
        ))!['result']['protocolVersion'],
        v,
      );
    }
    final list =
        (await api.dispatch(rpc('tools/list')))!['result']['tools'] as List;
    expect(list.map((t) => t['name']), [
      'get_world_model',
      'get_game_scene',
      'device_status',
      'screenshot',
      'get_ui_tree',
      'get_execution_history',
    ]);
    for (final name in [
      'tap',
      'run_skill',
      'stop_skill',
      'click_button',
      'shell',
      'open_app',
    ]) {
      expect((await api.dispatch(tool(name)))!['error']['code'], -32602);
    }
    expect(
      await api.dispatch({
        'jsonrpc': '2.0',
        'method': 'notifications/initialized',
      }),
      isNull,
    );
  });
  test(
    'reject malformed input, out of range coordinates and arbitrary targets before dispatch',
    () async {
      var called = false;
      final api = McpProtocol((n, a) async {
        called = true;
        return {};
      }, control: true);
      for (final req in [
        tool('tap', {'x': 0, 'y': 0}),
        tool('tap', {'x': -1, 'y': 20, 'frame_id': 'old'}),
        tool('open_app', {'app': 'settings'}),
        tool('open_app', {'app': 'practice', 'extra': true}),
        tool('run_skill', {'skill': 'anything'}),
        tool('swipe', {
          'x1': 0,
          'x2': 0,
          'y1': 1,
          'y2': 5,
          'frame_id': 'a',
          'duration_ms': 10000,
        }),
      ]) {
        expect((await api.dispatch(req))!['error']['code'], -32602);
      }
      expect(
        await api.dispatch(tool('open_app', {'app': 'maple'})..remove('id')),
        isNull,
      );
      expect(called, isFalse);
    },
  );
  test(
    'busy device rejects simultaneous calls, screenshot is MCP image plus frame metadata',
    () async {
      final gate = Completer<Json>();
      final api = McpProtocol((n, a) => gate.future, control: true);
      final first = api.dispatch(tool('screenshot'));
      expect(
        (await api.dispatch(
          tool('home', {'frame_id': 'a'}),
        ))!['result']['isError'],
        true,
      );
      gate.complete({
        'frame_id': 'a',
        'png': Uint8List.fromList([1, 2, 3]),
      });
      final content = (await first)!['result']['content'];
      expect(jsonDecode(content[0]['text']), {'frame_id': 'a'});
      expect(content[1], {
        'type': 'image',
        'mimeType': 'image/png',
        'data': 'AQID',
      });
    },
  );
  test('device denials do not leak stack traces', () async {
    final api = McpProtocol((n, a) async => throw Exception('internal secret'));
    final result = await api.dispatch(tool('screenshot'));
    expect(result!['result']['isError'], true);
    expect(jsonEncode(result), isNot(contains('internal secret')));
  });
}
