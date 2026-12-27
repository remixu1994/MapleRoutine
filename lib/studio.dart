import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'daily.dart';

const _channel = MethodChannel('maple/star');
const _mint = Color(0xff78ebc6);
const _muted = Color(0xffb8b9d7);
const _amber = Color(0xffffc47d);
const _labels = {
  'daily': '日常任务',
  'guild': '公会任务',
  'hermes': '其他调用',
  'practice': '操作练习',
};

class StudioPage extends StatefulWidget {
  const StudioPage({super.key, this.previewToolbar = false});
  final bool previewToolbar;
  @override
  State<StudioPage> createState() => _StudioState();
}

class _StudioState extends State<StudioPage> with WidgetsBindingObserver {
  Map data = {};
  Timer? serviceCheck;
  String? filter;
  bool issues = false, busy = false;
  bool previewShown = false;
  String get module => data['module'] ?? 'daily';
  String get selected => filter ?? module;
  bool get active => (data['active'] ?? '') != '';
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    send('state');
    serviceCheck = Timer.periodic(const Duration(seconds: 2), (_) {
      if (WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed &&
          ModalRoute.of(context)?.isCurrent == true &&
          (data['service'] != true || active)) {
        send('state');
      }
    });
  }

  @override
  void dispose() {
    serviceCheck?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) send('state');
  }

  void note(String msg) {
    if (mounted) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(msg)));
    }
  }

  Future<void> trialResults() async {
    final rows = await _channel.invokeListMethod<dynamic>('trialResults') ?? [];
    if (!mounted) return;
    if (rows.isEmpty) {
      note('本次没有触点记录，请确认录制状态和日常调度服务');
      return;
    }
    await Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (ctx) => Scaffold(
          appBar: AppBar(
            title: Text('本机测试 · ${rows.length} 次触摸'),
            actions: [
              TextButton(
                onPressed: () async {
                  await _channel.invokeMethod('clearTrial');
                  if (ctx.mounted) Navigator.pop(ctx);
                },
                child: const Text('清除'),
              ),
            ],
          ),
          body: ListView.builder(
            itemCount: rows.length,
            itemBuilder: (_, i) {
              final row = rows[i] as Map;
              Widget frame(String key, String label) {
                final bytes = row[key] as Uint8List?;
                if (bytes == null) return Text('$label · 缺帧或连续触摸');
                return Column(
                  children: [
                    Text('$label ${row['${key}Ms']} ms'),
                    AspectRatio(
                      aspectRatio: row['w'] / row['h'],
                      child: LayoutBuilder(
                        builder: (_, box) => Stack(
                          children: [
                            Positioned.fill(
                              child: Image.memory(bytes, fit: BoxFit.fill),
                            ),
                            if (key == 'before')
                              Positioned(
                                left: box.maxWidth * row['x'] / row['w'] - 11,
                                top: box.maxHeight * row['y'] / row['h'] - 11,
                                child: Container(
                                  width: 22,
                                  height: 22,
                                  decoration: BoxDecoration(
                                    shape: BoxShape.circle,
                                    border: Border.all(
                                      color: Colors.redAccent,
                                      width: 3,
                                    ),
                                    boxShadow: const [
                                      BoxShadow(
                                        color: Colors.white54,
                                        blurRadius: 4,
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                          ],
                        ),
                      ),
                    ),
                  ],
                );
              }

              return Card(
                child: Padding(
                  padding: const EdgeInsets.all(12),
                  child: Column(
                    children: [
                      Text(
                        '第 ${i + 1} 次  (${row['x']}, ${row['y']})  ·  ${row['w']} × ${row['h']}',
                      ),
                      frame('before', '按下前'),
                      frame('after', '按下后'),
                    ],
                  ),
                ),
              );
            },
          ),
        ),
      ),
    );
  }

  Future<void> send(String op, {String? id, bool? value}) async {
    if (busy) return;
    busy = true;
    try {
      if (op == 'service') {
        await _channel.invokeMethod('daily', {'op': 'service'});
        return;
      }
      final reply = await _channel.invokeMethod<String>('studio', {
        'op': op,
        if (id != null) 'module': id,
        if (value != null) 'value': value,
      });
      if (mounted && reply != null) {
        setState(() {
          data = jsonDecode(reply);
          if (op == 'module') {
            filter = null;
            issues = false;
          }
        });
        if (widget.previewToolbar &&
            !previewShown &&
            data['service'] == true &&
            !active) {
          previewShown = true;
          Future<void>.delayed(const Duration(milliseconds: 600), () {
            if (mounted &&
                ModalRoute.of(context)?.isCurrent == true &&
                !active) {
              send('previewToolbar');
            }
          });
        }
      }
    } on PlatformException catch (e) {
      note(e.message ?? '无法读取脚本中心');
    } finally {
      busy = false;
    }
  }

  Future<void> confirm(String op) async {
    final id = op == 'clear' ? selected : module;
    final title = {
      'basic': '启动日常',
      'teach': '示范录制',
      'delete': '删除示范',
      'clear': '清空记录',
    }[op]!;
    final yes = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text('${_labels[id]} · $title'),
        content: Text(
          op == 'basic'
              ? '请先进入游戏主界面。脚本会自动退出当前队伍，再打开日常助手并点击确定。游戏将按编辑表执行，可能涉及多个角色。不会切换 QQ。'
              : op == 'teach'
              ? '进入游戏后，先点「标一步」，再点目标或直线滑动。标记不会触发游戏，看到提示后再实际操作一次。\n\n等最后的结果页稳定后，点顶部绿色「完成保存」，将覆盖本模块原示范。避开账号、支付和授权页面。'
              : op == 'delete'
              ? '仅删除本模块的示范和画面特征，保留执行记录。'
              : '仅清空此分类的执行记录，保留已保存的示范。',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(op == 'teach' ? '进入游戏' : title),
          ),
        ],
      ),
    );
    if (yes == true && mounted) await send(op, id: id);
  }

  Widget panel(List<Widget> items) => Padding(
    padding: const EdgeInsets.only(bottom: 14),
    child: Material(
      color: const Color(0xff20213e),
      borderRadius: BorderRadius.circular(20),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: items,
        ),
      ),
    ),
  );
  Widget heading(String label, IconData icon) => Row(
    children: [
      Icon(icon, color: _mint, size: 20),
      const SizedBox(width: 8),
      Expanded(
        child: Text(
          label,
          style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700),
        ),
      ),
    ],
  );
  Widget hint(String s) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 8),
    child: Text(
      s,
      style: const TextStyle(color: _muted, height: 1.55, fontSize: 13),
    ),
  );
  String coords(Map m) {
    if (m['x'] == null && m['x1'] == null) return '';
    final start = '(${m['x'] ?? m['x1']}, ${m['y'] ?? m['y1']})';
    return m['x2'] == null ? start : '$start → (${m['x2']}, ${m['y2']})';
  }

  bool problem(Map e) => ['error', 'warning'].contains(e['level']);
  Widget event(Map e) {
    final t = DateTime.fromMillisecondsSinceEpoch(
      e['time'],
    ).toString().substring(5, 19);
    final origin = const {
      'local': '本机',
      'hermes': 'Hermes',
      'demo': '示范',
      'replay': '回放',
    }[e['source']];
    final pos = e['gesture'] ?? e;
    final color = problem(e) ? _amber : _mint;
    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(
        problem(e)
            ? Icons.report_problem_outlined
            : e['level'] == 'verified'
            ? Icons.verified_outlined
            : Icons.circle_outlined,
        color: color,
        size: 18,
      ),
      title: Text(
        e['action'],
        style: TextStyle(
          fontSize: 14,
          color: problem(e) ? color : Colors.white,
        ),
      ),
      subtitle: Text(
        [
          t,
          ?origin,
          if (coords(pos) != '')
            '${coords(pos)} / ${pos['width']}×${pos['height']}',
          if (e['duration_ms'] != null) '${e['duration_ms']} ms',
        ].join(' · '),
        style: const TextStyle(color: _muted, fontSize: 12),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final daily = module == 'daily', service = data['service'] == true;
    final steps = (data['steps'] ?? []) as List;
    final all = (data[filter ?? 'events'] ?? []) as List;
    final events = all.reversed
        .cast<Map>()
        .where((e) => !issues || problem(e))
        .toList();
    return Scaffold(
      appBar: AppBar(
        title: const Text('脚本中心'),
        actions: [
          IconButton(
            tooltip: '刷新记录',
            onPressed: () => send('state'),
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 630),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
              children: [
                SegmentedButton<String>(
                  segments: const [
                    ButtonSegment(
                      value: 'daily',
                      label: Text('日常任务'),
                      icon: Icon(Icons.event_repeat_rounded),
                    ),
                    ButtonSegment(
                      value: 'guild',
                      label: Text('公会任务'),
                      icon: Icon(Icons.shield_outlined),
                    ),
                  ],
                  showSelectedIcon: false,
                  selected: {module},
                  onSelectionChanged: active
                      ? null
                      : (s) => send('module', id: s.first),
                ),
                const SizedBox(height: 16),
                if (!service)
                  panel([
                    heading('日常调度服务未开启', Icons.info_outline),
                    hint('顶部提示、标记和回放需要此无障碍服务。'),
                    OutlinedButton(
                      onPressed: () => send('service'),
                      child: const Text('前往无障碍设置'),
                    ),
                  ]),
                panel([
                  heading('无标记录制 · 实机测试', Icons.touch_app),
                  hint(
                    'Android 14+ · 进入游戏后点开始录制，临时启用触摸探索并立即委托手势。仅在游戏主界面测试，避开登录、聊天、支付等敏感页面。',
                  ),
                  hint('最多 90 秒或 20 次首指触摸。前后截图仅局部遮挡，在本机服务内存暂存，重录会覆盖。停止后回这里查看。'),
                  Wrap(
                    spacing: 10,
                    children: [
                      FilledButton(
                        onPressed: service && !active
                            ? () => send('trial')
                            : null,
                        child: const Text('进入游戏测试'),
                      ),
                      OutlinedButton(
                        onPressed: active ? null : trialResults,
                        child: const Text('查看前后画面'),
                      ),
                    ],
                  ),
                ]),
                panel([
                  heading(
                    '${_labels[module]} · ${steps.length} 步示范',
                    daily
                        ? Icons.calendar_today_outlined
                        : Icons.shield_outlined,
                  ),
                  if (daily)
                    ListTile(
                      leading: const Icon(Icons.play_circle_outline),
                      title: const Text('一键启动日常'),
                      subtitle: const Text('检查并退出队伍，再按游戏编辑表执行'),
                      enabled: service && !active,
                      onTap: service && !active ? () => confirm('basic') : null,
                    ),
                  if (daily)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: const Text('内置日常调度'),
                      subtitle: const Text('账号、定时与执行进度'),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: active
                          ? null
                          : () async {
                              await Navigator.push(
                                context,
                                MaterialPageRoute(
                                  builder: (_) => const DailyPage(),
                                ),
                              );
                              if (mounted) send('state');
                            },
                    ),
                  hint(
                    daily
                        ? '示范独立保存，定时任务沿用内置流程。'
                        : '从游戏主界面开始，逐步标记你的公会流程。保存后可逐步确认回放，最后核对结果页。',
                  ),
                  if ((data['message'] ?? '') != '')
                    Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: Text(
                        data['message'],
                        style: const TextStyle(color: _amber),
                      ),
                    ),
                  if (active)
                    FilledButton(
                      onPressed: () => send('stop'),
                      child: const Text('停止当前脚本'),
                    )
                  else
                    Wrap(
                      spacing: 10,
                      runSpacing: 6,
                      children: [
                        FilledButton.icon(
                          style: FilledButton.styleFrom(
                            backgroundColor: _mint,
                            foregroundColor: const Color(0xff112836),
                          ),
                          onPressed: service ? () => confirm('teach') : null,
                          icon: const Icon(Icons.fiber_manual_record, size: 16),
                          label: Text(steps.isEmpty ? '开始示范' : '重新示范'),
                        ),
                        OutlinedButton.icon(
                          onPressed: service && steps.isNotEmpty
                              ? () => send('play')
                              : null,
                          icon: const Icon(Icons.play_arrow_rounded),
                          label: const Text('逐步回放'),
                        ),
                        if (service)
                          TextButton.icon(
                            onPressed: () => send('previewToolbar'),
                            icon: const Icon(
                              Icons.view_week_outlined,
                              size: 18,
                            ),
                            label: const Text('预览录制栏'),
                          ),
                      ],
                    ),
                  if (steps.isNotEmpty)
                    ExpansionTile(
                      tilePadding: EdgeInsets.zero,
                      title: const Text('查看示范步骤'),
                      children: [
                        hint('按 1920 × 864 横屏坐标展示，回放按当前屏幕换算。'),
                        for (final (i, s) in steps.indexed)
                          ListTile(
                            contentPadding: EdgeInsets.zero,
                            leading: Text(
                              '${i + 1}',
                              style: const TextStyle(color: _mint),
                            ),
                            title: Text(s['label']),
                            subtitle: Text(coords(s)),
                          ),
                        TextButton(
                          onPressed: active ? null : () => confirm('delete'),
                          child: const Text('删除示范'),
                        ),
                      ],
                    ),
                ]),
                panel([
                  heading('提示与记录', Icons.tune),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('顶部动作提示'),
                    subtitle: const Text('橙色标出异常和待确认步骤'),
                    value: data['overlay'] == true,
                    onChanged: (v) => send('overlay', value: v),
                  ),
                  if (service && data['overlay'] == true)
                    Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton.icon(
                        onPressed: active ? null : () => send('preview'),
                        icon: const Icon(Icons.visibility_outlined, size: 18),
                        label: const Text('预览异常提示'),
                      ),
                    ),
                  const Divider(),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('记录执行过程'),
                    subtitle: const Text('保存动作、坐标、耗时和异常'),
                    value: data['recording'] == true,
                    onChanged: (v) => send('record', value: v),
                  ),
                  hint(
                    '每类保留最近 160 条。Hermes 可用 get_execution_history 读取已保存的示范和最近 40 条记录。画面特征只留在本机。',
                  ),
                ]),
                panel([
                  heading('执行记录 · ${all.length}', Icons.history),
                  Wrap(
                    spacing: 8,
                    children: [
                      for (final id in [module, 'hermes', 'practice'])
                        ChoiceChip(
                          label: Text(_labels[id]!),
                          showCheckmark: false,
                          selected: selected == id,
                          onSelected: (_) => setState(() {
                            filter = id == module ? null : id;
                          }),
                        ),
                      FilterChip(
                        label: const Text('仅异常'),
                        selected: issues,
                        onSelected: (v) => setState(() => issues = v),
                      ),
                    ],
                  ),
                  if (events.isEmpty)
                    hint(
                      issues
                          ? '当前没有异常记录。'
                          : data['recording'] == true
                          ? '还没有记录，执行后点右上角刷新。'
                          : '开启「记录执行过程」后，新的动作会显示在这里。',
                    ),
                  if (all.isNotEmpty)
                    Wrap(
                      children: [
                        TextButton(
                          onPressed: () async {
                            await Clipboard.setData(
                              ClipboardData(
                                text: jsonEncode({
                                  'module': selected,
                                  'events': events.reversed.toList(),
                                  if (filter == null) 'demonstration': steps,
                                }),
                              ),
                            );
                            note('已复制当前筛选的记录');
                          },
                          child: const Text('复制记录'),
                        ),
                        TextButton(
                          onPressed: () => confirm('clear'),
                          child: const Text('清空记录'),
                        ),
                      ],
                    ),
                  for (final row in events) event(row),
                ]),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
