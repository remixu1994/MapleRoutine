import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:maple_event_helper/studio.dart';

void main() {
  testWidgets('日常与公会隔离，示范需确认，异常筛选和删除范围正确', (tester) async {
    tester.view.physicalSize = const Size(370, 920);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    const channel = MethodChannel('maple/star');
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    final calls = <Map>[];
    var module = 'daily', record = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      final args = call.arguments as Map;
      calls.add(args);
      if (args['op'] == 'module') module = args['module'];
      if (args['op'] == 'record') record = args['value'];
      return jsonEncode({
        'module': module,
        'service': true,
        'overlay': true,
        'recording': record,
        'steps': module == 'daily'
            ? []
            : [
                {'label': '打开菜单', 'x': 1790, 'y': 45},
              ],
        'events': [
          {
            'time': 1600000000000,
            'level': 'sent',
            'action': '手势已发出',
            'source': 'local',
          },
          {
            'time': 1600000000200,
            'level': 'error',
            'action': '结果页不符',
            'source': 'replay',
          },
        ],
      });
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: StudioPage()));
    await tester.pumpAndSettle();
    Future<void> tap(String text) async {
      final finder = find.text(text).last;
      await tester.ensureVisible(finder);
      await tester.pumpAndSettle();
      await tester.tap(finder);
      await tester.pumpAndSettle();
    }

    expect(find.text('内置日常调度'), findsOneWidget);
    await tap('一键启动日常');
    expect(find.textContaining('自动退出当前队伍'), findsOneWidget);
    await tap('取消');
    expect(calls.any((m) => m['op'] == 'basic'), isFalse);
    await tap('一键启动日常');
    await tap('启动日常');
    expect(
      calls.any((m) => m['op'] == 'basic' && m['module'] == 'daily'),
      isTrue,
    );
    await tester.drag(find.byType(ListView).first, const Offset(0, 700));
    await tester.pumpAndSettle();
    await tap('公会任务');
    expect(find.text('一键启动日常'), findsNothing);
    expect(find.text('公会任务 · 1 步示范'), findsOneWidget);
    expect(find.text('内置日常调度'), findsNothing);
    await tap('预览录制栏');
    expect(calls.last, {'op': 'previewToolbar'});
    await tap('重新示范');
    expect(find.textContaining('完成保存'), findsOneWidget);
    expect(calls.any((m) => m['op'] == 'teach'), isFalse);
    await tap('取消');
    await tap('记录执行过程');
    expect(record, isTrue);
    await tap('仅异常');
    expect(find.text('手势已发出'), findsNothing);
    expect(find.text('结果页不符'), findsOneWidget);
    await tap('清空记录');
    await tap('清空记录');
    expect(calls.last, {'op': 'clear', 'module': 'guild'});
    expect(tester.takeException(), isNull);
  });
}
