import 'dart:async';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'review.dart';
import 'daily.dart';
import 'mcp_page.dart';
import 'studio.dart';

const channel = MethodChannel('maple/star');
const mint = Color(0xff78ebc6);
const muted = Color(0xffb1b1cd);
const panel = Color(0xff20213e);
const gold = Color(0xffffd48a);

void main() => runApp(const MapleApp());

class MapleApp extends StatelessWidget {
  const MapleApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: '枫岛活动助手',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      brightness: Brightness.dark,
      useMaterial3: true,
      colorScheme: ColorScheme.fromSeed(
        seedColor: const Color(0xffa29aff),
        brightness: Brightness.dark,
      ),
      scaffoldBackgroundColor: const Color(0xff11122a),
      appBarTheme: const AppBarTheme(
        backgroundColor: Color(0xff11122a),
        scrolledUnderElevation: 0,
      ),
      listTileTheme: const ListTileThemeData(iconColor: Color(0xffc8c1ff)),
      dividerColor: const Color(0xff38395a),
    ),
    home: const HomePage(),
    routes: {
      '/mcp': (_) => const McpPage(),
      '/studio': (_) => const StudioPage(),
      '/studio-preview': (_) => const StudioPage(previewToolbar: true),
    },
  );
}

class HomePage extends StatefulWidget {
  const HomePage({super.key});
  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> with WidgetsBindingObserver {
  Map state = {};
  Timer? poll;
  bool busy = false;
  bool get running => state['running'] == true;
  bool get tapEnabled => state['tapMode'] == true;
  bool get canTrace => state['gestures'] == true;
  bool get permitted => state['overlay'] == true;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    refresh();
    poll = Timer.periodic(const Duration(seconds: 2), (_) {
      if (WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed &&
          !busy) {
        refresh();
      }
    });
  }

  @override
  void dispose() {
    poll?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState s) {
    if (s == AppLifecycleState.resumed) refresh();
  }

  Future<void> refresh() async {
    final current = await channel.invokeMapMethod('state');
    if (mounted && current != null) setState(() => state = current);
  }

  Future<void> setTapMode(bool enabled) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      await channel.invokeMethod('tapMode', {'enabled': enabled});
      if (mounted) await refresh();
    } on PlatformException catch (e) {
      if (mounted) toast(e.message ?? '请前往系统无障碍设置开启点按连星');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> act(String action) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      final response = await channel.invokeMethod(action);
      if (!mounted) return;
      if (action == 'pick' && response is Map) {
        await Navigator.of(
          context,
        ).push(MaterialPageRoute(builder: (_) => Review(initial: response)));
      }
      if (action == 'start' && response == true) {
        await Future<void>.delayed(const Duration(milliseconds: 450));
        if (!mounted) return;
        await refresh();
        if (mounted && running) toast('助手已启动，请切换到游戏并进入守护星座');
      }
      await refresh();
    } on PlatformException catch (e) {
      if (mounted) toast(e.message ?? '操作失败，请重试');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  void toast(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  Future<void> settings() async {
    await Navigator.of(
      context,
    ).push(MaterialPageRoute(builder: (_) => Settings(initial: Map.of(state))));
    await refresh();
  }

  @override
  Widget build(BuildContext context) {
    final label = running
        ? '停止助手'
        : permitted
        ? '启动助手'
        : '开启悬浮窗权限';
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(21, 16, 21, 28),
              child: ListBody(
                children: [
                  Row(
                    children: [
                      const Icon(
                        Icons.auto_awesome_rounded,
                        color: gold,
                        size: 25,
                      ),
                      const SizedBox(width: 9),
                      const Expanded(
                        child: Text(
                          '枫岛活动助手',
                          style: TextStyle(
                            fontSize: 21,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                      TextButton(
                        onPressed: () => Navigator.push(
                          context,
                          MaterialPageRoute(builder: (_) => const McpPage()),
                        ),
                        child: const Text('MCP'),
                      ),
                      IconButton(
                        onPressed: settings,
                        tooltip: '识别设置',
                        icon: const Icon(Icons.tune_rounded),
                      ),
                    ],
                  ),
                  const SizedBox(height: 22),
                  Row(
                    children: [
                      const Text(
                        '活动列表',
                        style: TextStyle(fontSize: 15, color: muted),
                      ),
                      const Spacer(),
                      Icon(
                        Icons.circle,
                        size: 8,
                        color: running ? mint : muted,
                      ),
                      const SizedBox(width: 7),
                      Text(
                        running ? '运行中' : '未启动',
                        style: TextStyle(
                          color: running ? mint : muted,
                          fontSize: 13,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Container(
                    clipBehavior: Clip.antiAlias,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(26),
                      gradient: const LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [
                          Color(0xff393675),
                          Color(0xff584099),
                          Color(0xff272955),
                        ],
                      ),
                      border: Border.all(color: const Color(0xff7063b1)),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        const SizedBox(
                          height: 141,
                          child: CustomPaint(painter: Sky()),
                        ),
                        Padding(
                          padding: const EdgeInsets.fromLTRB(21, 0, 21, 21),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              const Text(
                                '守护星座',
                                style: TextStyle(
                                  fontSize: 28,
                                  fontWeight: FontWeight.w700,
                                  letterSpacing: 1,
                                ),
                              ),
                              const SizedBox(height: 5),
                              Text(
                                tapEnabled && canTrace
                                    ? '出现「点棋盘连线」后，轻点棋盘任意位置，每次自动划一条。'
                                    : '沿箭头从绿圈划到红圈，让星星之和等于 10。',
                                style: const TextStyle(
                                  color: Color(0xffe1dff7),
                                  height: 1.6,
                                ),
                              ),
                              const SizedBox(height: 20),
                              FilledButton.icon(
                                style: FilledButton.styleFrom(
                                  backgroundColor: running
                                      ? const Color(0xffffa5b3)
                                      : gold,
                                  foregroundColor: const Color(0xff241e42),
                                  minimumSize: const Size(0, 52),
                                ),
                                onPressed: busy
                                    ? null
                                    : () => act(
                                        running
                                            ? 'stop'
                                            : permitted
                                            ? 'start'
                                            : 'permission',
                                      ),
                                icon: Icon(
                                  running
                                      ? Icons.stop_rounded
                                      : Icons.play_arrow_rounded,
                                ),
                                label: Text(
                                  label,
                                  style: const TextStyle(
                                    fontWeight: FontWeight.bold,
                                    fontSize: 16,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                  if (busy) const LinearProgressIndicator(),
                  const SizedBox(height: 14),
                  Material(
                    color: panel,
                    borderRadius: BorderRadius.circular(20),
                    child: ListTile(
                      leading: const Icon(
                        Icons.account_tree_outlined,
                        color: gold,
                      ),
                      title: const Text('脚本中心'),
                      subtitle: const Text('日常与公会 · 示范录制 · 执行记录'),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => Navigator.pushNamed(context, '/studio'),
                    ),
                  ),
                  const SizedBox(height: 14),
                  Material(
                    color: panel,
                    borderRadius: BorderRadius.circular(20),
                    child: ListTile(
                      leading: const Icon(
                        Icons.event_repeat_rounded,
                        color: mint,
                      ),
                      title: const Text('日常调度'),
                      subtitle: const Text('三个 QQ 账号 · 定时执行与补跑'),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(builder: (_) => const DailyPage()),
                      ),
                    ),
                  ),
                  if (!running && (state['message'] ?? '').isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(top: 12),
                      child: Text(
                        state['message'],
                        style: const TextStyle(color: Colors.orangeAccent),
                      ),
                    ),
                  const SizedBox(height: 18),
                  Material(
                    color: panel,
                    borderRadius: BorderRadius.circular(20),
                    clipBehavior: Clip.antiAlias,
                    child: Column(
                      children: [
                        SwitchListTile(
                          secondary: const Icon(Icons.touch_app_outlined),
                          title: const Text('点按连星'),
                          value: tapEnabled,
                          onChanged: busy ? null : setTapMode,
                          subtitle: Text(
                            !tapEnabled
                                ? '开启后按一下棋盘，自动划一条线。需要系统无障碍手势权限。'
                                : canTrace
                                ? '已就绪 · 一次轻点只连一组'
                                : '还需开启「枫岛活动助手 · 点按连星」无障碍服务，当前仍需手划。',
                            style: const TextStyle(
                              color: muted,
                              fontSize: 12,
                              height: 1.5,
                            ),
                          ),
                        ),
                        if (tapEnabled && !canTrace)
                          TextButton.icon(
                            onPressed: busy ? null : () => setTapMode(true),
                            icon: const Icon(
                              Icons.open_in_new_rounded,
                              size: 17,
                            ),
                            label: const Text('打开无障碍设置'),
                          ),
                        const Divider(height: 1, indent: 54),
                        ListTile(
                          leading: const Icon(Icons.image_search_rounded),
                          title: const Text('截图识别与校准'),
                          subtitle: const Text(
                            '导入横屏截图，预览推荐路线',
                            style: TextStyle(color: muted, fontSize: 12),
                          ),
                          trailing: const Icon(Icons.chevron_right),
                          onTap: busy ? null : () => act('pick'),
                        ),
                        const Divider(height: 1, indent: 54),
                        ListTile(
                          leading: const Icon(Icons.layers_outlined),
                          title: const Text('悬浮窗权限'),
                          trailing: Text(
                            permitted ? '已开启' : '去开启 ›',
                            style: TextStyle(color: permitted ? mint : gold),
                          ),
                          onTap: () => act('permission'),
                        ),
                        const Divider(height: 1, indent: 54),
                        ListTile(
                          leading: const Icon(Icons.screen_share_outlined),
                          title: const Text('屏幕捕获'),
                          trailing: Text(
                            running ? '已授权' : '启动时授权',
                            style: TextStyle(color: running ? mint : muted),
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 18),
                  const Text(
                    '使用说明',
                    style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
                  ),
                  const SizedBox(height: 8),
                  const Text(
                    '启动后共享整个屏幕并切回游戏。助手优先清盘，先显示覆盖格数和预计得分，1.5 秒后逐条提示。完整开局按 90 秒估算，清盘后每剩 1 秒加 1 分。点击悬浮球可暂停、校准或关闭，拖动可移开。暂停期间仍保持授权，结束请关闭助手。',
                    style: TextStyle(color: muted, height: 1.65, fontSize: 13),
                  ),
                  const SizedBox(height: 10),
                  const Text(
                    '守护星座仅在本机分析屏幕，不保存或上传画面。',
                    style: TextStyle(fontSize: 12, color: muted),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class Sky extends CustomPainter {
  const Sky();
  @override
  void paint(Canvas c, Size s) {
    final r = math.Random(48);
    final p = Paint();
    for (int i = 0; i < 74; i++) {
      p.color = Colors.white.withValues(alpha: r.nextDouble() * .6);
      c.drawCircle(
        Offset(r.nextDouble() * s.width, r.nextDouble() * s.height),
        r.nextDouble() * 1.4,
        p,
      );
    }
    final points = [
      Offset(s.width * .12, 99),
      Offset(s.width * .30, 49),
      Offset(s.width * .47, 86),
      Offset(s.width * .69, 38),
      Offset(s.width * .87, 77),
    ];
    p
      ..color = const Color(0x99ffdf9c)
      ..strokeWidth = 1.5;
    for (var i = 1; i < points.length; i++) {
      c.drawLine(points[i - 1], points[i], p);
    }
    for (var i = 0; i < points.length; i++) {
      final a = points[i];
      final rad = i == 3 ? 22.0 : 12.0;
      p.shader = RadialGradient(
        colors: [i == 3 ? gold : mint, const Color(0x00ffdd99)],
      ).createShader(Rect.fromCircle(center: a, radius: rad * 2));
      c.drawCircle(a, rad * 2, p);
      p.shader = null;
      p.color = i == 3 ? gold : const Color(0xfffdf7df);
      c.drawPath(
        Path()
          ..moveTo(a.dx, a.dy - rad)
          ..relativeLineTo(rad * .27, rad * .73)
          ..relativeLineTo(rad * .65, rad * .27)
          ..relativeLineTo(-rad * .65, rad * .27)
          ..relativeLineTo(-rad * .27, rad * .73)
          ..relativeLineTo(-rad * .27, -rad * .73)
          ..relativeLineTo(-rad * .65, -rad * .27)
          ..relativeLineTo(rad * .65, -rad * .27)
          ..close(),
        p,
      );
    }
  }

  @override
  bool shouldRepaint(Sky oldDelegate) => false;
}

class Settings extends StatefulWidget {
  final Map initial;
  const Settings({super.key, required this.initial});
  @override
  State<Settings> createState() => _SettingsState();
}

class _SettingsState extends State<Settings> {
  late final Map options = widget.initial;
  Widget choice(String title, String key, Map<int, String> choices) => Padding(
    padding: const EdgeInsets.only(bottom: 24),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(title, style: const TextStyle(fontSize: 16)),
        const SizedBox(height: 10),
        Wrap(
          spacing: 10,
          children: [
            for (final option in choices.entries)
              ChoiceChip(
                label: Text(option.value),
                selected: options[key] == option.key,
                onSelected: (_) {
                  setState(() => options[key] = option.key);
                  channel.invokeMethod('settings', {key: option.key});
                },
              ),
          ],
        ),
      ],
    ),
  );
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('识别设置')),
    body: SafeArea(
      child: ListView(
        padding: const EdgeInsets.all(22),
        children: [
          choice('点按连星速度', 'speed', {0: '原速', 1: '快速', 2: '极速'}),
          const Padding(
            padding: EdgeInsets.only(bottom: 20),
            child: Text(
              '仅在点按连星时生效。若起点未选中或转弯漏星，请降低一档。',
              style: TextStyle(color: muted, height: 1.5),
            ),
          ),
          choice('识别频率', 'hz', {4: '4 次/秒', 8: '8 次/秒', 12: '12 次/秒'}),
          choice('路径颜色', 'color', {0: '星光金', 1: '冰川蓝', 2: '樱花粉'}),
          choice('线条粗细', 'width', {2: '细', 3: '标准', 5: '粗'}),
          const Divider(),
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('棋盘定位'),
            subtitle: Text(
              options['manual'] == true ? '已保存校准，相同比例下生效' : '自动定位',
            ),
            trailing: TextButton(
              onPressed: options['manual'] == true
                  ? () async {
                      await channel.invokeMethod('reset');
                      if (mounted) setState(() => options['manual'] = false);
                    }
                  : null,
              child: const Text('恢复自动'),
            ),
          ),
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('数字 9 样本'),
            subtitle: Text(options['nine'] == true ? '已补录' : '可从截图中补录'),
            trailing: TextButton(
              onPressed: options['nine'] == true
                  ? () async {
                      await channel.invokeMethod('clearNine');
                      if (mounted) setState(() => options['nine'] = false);
                    }
                  : null,
              child: const Text('清除'),
            ),
          ),
          const SizedBox(height: 16),
          const Text(
            '优先覆盖全部剩余格，再比较连线得分和预计时间奖励。按起点从左到右提示，同列优先就近连线。已点亮的星星不会重复使用。识别频率越高，耗电越多。',
            style: TextStyle(color: muted, height: 1.6),
          ),
        ],
      ),
    ),
  );
}
