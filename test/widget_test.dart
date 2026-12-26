import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:maple_event_helper/main.dart';

void main() {
  testWidgets('权限引导、活动入口和设置保存', (tester) async {
    final calls = <String>[];
    final saved = <String, int>{};
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      if (call.method == 'settings') {
        saved.addAll(Map<String, int>.from(call.arguments as Map));
      }
      if (call.method == 'state') {
        return {
          'overlay': false,
          'running': false,
          'hz': 8,
          'speed': 1,
          'width': 3,
          'color': 0,
        };
      }
      return null;
    });
    await tester.pumpWidget(const MapleApp());
    await tester.pump();
    expect(find.text('守护星座'), findsOneWidget);
    await tester.tap(find.text('开启悬浮窗权限'));
    await tester.pumpAndSettle();
    expect(calls, contains('permission'));
    await tester.tap(find.byTooltip('识别设置'));
    await tester.pumpAndSettle();
    bool selected(String name) => tester
        .widget<ChoiceChip>(find.widgetWithText(ChoiceChip, name))
        .selected;
    expect(selected('快速'), isTrue);
    await tester.tap(find.text('极速'));
    await tester.pumpAndSettle();
    expect(saved['speed'], 2);
    expect(selected('极速'), isTrue);
    await tester.tap(find.text('原速'));
    await tester.pumpAndSettle();
    expect(selected('原速'), isTrue);
    await tester.tap(find.text('12 次/秒'));
    await tester.pumpAndSettle();
    expect(saved, {'speed': 0, 'hz': 12});
    await tester.pumpWidget(const SizedBox());
    messenger.setMockMethodCallHandler(channel, null);
  });
  testWidgets('已授权时可启动并停止助手', (tester) async {
    tester.view.physicalSize = const Size(360, 760);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    bool running = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'state') {
        return {'overlay': true, 'running': running};
      }
      if (call.method == 'start') {
        running = true;
        return true;
      }
      if (call.method == 'stop') {
        running = false;
      }
      return null;
    });
    await tester.pumpWidget(const MapleApp());
    await tester.pump();
    await tester.tap(find.text('启动助手'));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    await tester.pumpAndSettle();
    expect(find.text('停止助手'), findsOneWidget);
    await tester.tap(find.text('停止助手'));
    await tester.pumpAndSettle();
    expect(running, isFalse);
    await tester.pumpWidget(const SizedBox());
    messenger.setMockMethodCallHandler(channel, null);
  });
  testWidgets('点按连星先引导授权，连接后可退回手划', (tester) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    bool enabled = false, connected = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'state') {
        return {'tapMode': enabled, 'gestures': connected};
      }
      if (call.method == 'tapMode') {
        enabled = call.arguments['enabled'] as bool;
      }
      return null;
    });
    await tester.pumpWidget(const MapleApp());
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('点按连星'));
    await tester.tap(find.text('点按连星'));
    await tester.pumpAndSettle();
    expect(enabled, isTrue);
    expect(find.text('打开无障碍设置'), findsOneWidget);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
    connected = true;
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();
    expect(find.textContaining('已就绪'), findsOneWidget);
    await tester.tap(find.text('点按连星'));
    await tester.pumpAndSettle();
    expect(enabled, isFalse);
    expect(find.textContaining('沿箭头'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    messenger.setMockMethodCallHandler(channel, null);
  });
}
