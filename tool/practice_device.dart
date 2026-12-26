// Separate lab test entry point. The regular app has no auto-test route.
import 'package:flutter/material.dart';
import 'package:maple_event_helper/main.dart';
import 'package:maple_event_helper/mcp_page.dart';

void main() {
  final binding = WidgetsFlutterBinding.ensureInitialized();
  if (binding.platformDispatcher.defaultRouteName != '/practice-test') {
    runApp(const MapleApp());
    return;
  }
  runApp(
    MaterialApp(
      theme: ThemeData.dark(),
      initialRoute: '/',
      home: McpPage(
        onDeviceTest: (result) => debugPrint('MaplePractice: $result'),
      ),
    ),
  );
}
