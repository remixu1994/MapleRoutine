// Generate the Hermes-side catalogue from the same schemas as the APK.
import 'dart:convert';
import 'dart:io';
import 'package:maple_event_helper/mcp_protocol.dart';

void main() {
  stdout.writeln(jsonEncode(mcpTools));
}
