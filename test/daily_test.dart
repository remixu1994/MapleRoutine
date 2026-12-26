import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:maple_event_helper/main.dart';
import 'package:maple_event_helper/daily.dart';

void main() {
  testWidgets('日常调度进度、暂停、继续和停止', (tester) async {
    final calls = <String>[];
    var mode = 'idle';
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'daily');
      final op = call.arguments['op'] as String;
      calls.add(op);
      mode = switch (op) {
        'pause' => 'paused',
        'stop' => 'idle',
        'start' || 'resume' => 'running',
        _ => mode,
      };
      return {
        'mode': mode,
        'enabled': true,
        'mask': 5,
        'time': 503,
        'note': '已连接',
        'sdk': 35,
        'account': 1,
      };
    });
    await tester.pumpWidget(const MaterialApp(home: DailyPage()));
    await tester.pumpAndSettle();
    expect(find.text('2 / 3'), findsOneWidget);
    expect(find.text('已完成'), findsNWidgets(2));
    expect(find.text('每天  08:23'), findsOneWidget);
    for (final label in ['开始日常', '暂停', '继续执行', '停止']) {
      await tester.tap(find.text(label));
      await tester.pumpAndSettle();
    }
    expect(
      calls,
      containsAllInOrder(['state', 'start', 'pause', 'resume', 'stop']),
    );
    await tester.pumpWidget(const SizedBox());
    messenger.setMockMethodCallHandler(channel, null);
  });
}
