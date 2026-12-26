import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

const _channel = MethodChannel('maple/star');
const _mint = Color(0xff78ebc6);
const _muted = Color(0xffb8b9d7);

class DailyPage extends StatefulWidget {
  const DailyPage({super.key});
  @override
  State<DailyPage> createState() => _DailyState();
}

class _DailyState extends State<DailyPage> {
  Map data = {};
  Timer? timer;
  bool busy = false;
  @override
  void initState() {
    super.initState();
    send('state');
    timer = Timer.periodic(const Duration(seconds: 2), (_) {
      if (WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed) {
        send('state');
      }
    });
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  Future<void> send(String op, [Object? value]) async {
    if (busy) return;
    busy = true;
    try {
      final next = await _channel.invokeMapMethod('daily', {
        'op': op,
        'value': value,
      });
      if (mounted && next != null) setState(() => data = next);
    } on PlatformException catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(e.message ?? '操作失败')));
      }
    } finally {
      busy = false;
    }
  }

  Future<void> time() async {
    final t = data['time'] as int? ?? -1;
    final chosen = await showTimePicker(
      context: context,
      initialTime: t < 0
          ? TimeOfDay.now()
          : TimeOfDay(hour: t ~/ 60, minute: t % 60),
      helpText: '每天启动时间',
      cancelText: '取消',
      confirmText: '保存',
    );
    if (chosen != null) {
      await send('schedule', chosen.hour * 60 + chosen.minute);
    }
  }

  Widget section(List<Widget> items) => Padding(
    padding: const EdgeInsets.only(bottom: 14),
    child: Material(
      color: const Color(0xff20213e),
      borderRadius: BorderRadius.circular(20),
      clipBehavior: Clip.antiAlias,
      child: Column(children: items),
    ),
  );
  Widget option(
    IconData icon,
    String title,
    String sub,
    String cmd, {
    String? end,
  }) => ListTile(
    leading: Icon(icon, color: _mint),
    title: Text(title),
    subtitle: Text(sub, style: const TextStyle(color: _muted, fontSize: 12)),
    trailing: end == null
        ? const Icon(Icons.chevron_right)
        : Text(end, style: const TextStyle(color: _mint)),
    onTap: () => send(cmd),
  );
  @override
  Widget build(BuildContext context) {
    final mode = data['mode'] ?? 'idle';
    final mask = data['mask'] as int? ?? 0;
    final count = [1, 2, 4].where((v) => mask & v != 0).length;
    final t = data['time'] as int? ?? -1;
    final live = mode == 'running';
    final enabled = data['enabled'] == true;
    final supported = (data['sdk'] ?? 0) >= 30;
    final logs = (data['log'] as List?) ?? [];
    return Scaffold(
      appBar: AppBar(title: const Text('日常调度')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(18, 10, 18, 36),
              children: [
                Container(
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(24),
                    gradient: const LinearGradient(
                      colors: [Color(0xff443d86), Color(0xff25274c)],
                      end: Alignment.bottomRight,
                    ),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          const Text(
                            '今日进度',
                            style: TextStyle(
                              fontSize: 17,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          const Spacer(),
                          Text(
                            '$count / 3',
                            style: const TextStyle(
                              fontSize: 22,
                              color: _mint,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 16),
                      Row(
                        children: [
                          for (int i = 0; i < 3; i++)
                            Expanded(
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                  vertical: 12,
                                ),
                                margin: const EdgeInsets.symmetric(
                                  horizontal: 3,
                                ),
                                decoration: BoxDecoration(
                                  borderRadius: BorderRadius.circular(14),
                                  color: Colors.black12,
                                ),
                                child: Column(
                                  children: [
                                    Text('账号 ${'ABC'[i]}'),
                                    const SizedBox(height: 6),
                                    Text(
                                      mask & (1 << i) != 0
                                          ? '已完成'
                                          : data['account'] == i
                                          ? '当前账号'
                                          : '待执行',
                                      style: TextStyle(
                                        fontSize: 12,
                                        color: mask & (1 << i) != 0
                                            ? _mint
                                            : _muted,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                        ],
                      ),
                      const SizedBox(height: 14),
                      Text(
                        data['note'] ?? '读取中…',
                        style: const TextStyle(fontSize: 13),
                      ),
                      const SizedBox(height: 14),
                      Row(
                        children: [
                          Expanded(
                            child: FilledButton.icon(
                              style: FilledButton.styleFrom(
                                backgroundColor: _mint,
                                foregroundColor: const Color(0xff142839),
                              ),
                              onPressed: !supported
                                  ? null
                                  : () => send(
                                      live
                                          ? 'pause'
                                          : !enabled
                                          ? 'service'
                                          : mode == 'idle'
                                          ? 'start'
                                          : 'resume',
                                    ),
                              icon: Icon(
                                live ? Icons.pause : Icons.play_arrow_rounded,
                              ),
                              label: Text(
                                live
                                    ? '暂停'
                                    : !enabled
                                    ? '开启日常服务'
                                    : mode == 'idle'
                                    ? '开始日常'
                                    : '继续执行',
                              ),
                            ),
                          ),
                          if (mode != 'idle') ...[
                            const SizedBox(width: 10),
                            OutlinedButton(
                              onPressed: () => send('stop'),
                              child: const Text('停止'),
                            ),
                          ],
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
                if (data['needBind'] == true)
                  section([
                    const ListTile(
                      title: Text('确认当前角色的归属'),
                      subtitle: Text(
                        'A、B、C 对应首次识别的 QQ 列表顺序。确认后再点继续。如无法确认，请停止并核对。',
                      ),
                    ),
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                      children: [
                        for (int i = 0; i < 3; i++)
                          TextButton(
                            onPressed: () => send('bind', i),
                            child: Text('账号 ${'ABC'[i]}'),
                          ),
                      ],
                    ),
                  ]),
                section([
                  ListTile(
                    leading: const Icon(Icons.schedule_rounded, color: _mint),
                    title: Text(
                      t < 0
                          ? '设置每日时间'
                          : '每天  ${(t ~/ 60).toString().padLeft(2, '0')}:${(t % 60).toString().padLeft(2, '0')}',
                    ),
                    subtitle: const Text(
                      '锁屏时等待解锁，只补跑当天未完成的账号',
                      style: TextStyle(color: _muted, fontSize: 12),
                    ),
                    onTap: time,
                    trailing: t < 0
                        ? const Icon(Icons.chevron_right)
                        : IconButton(
                            tooltip: '关闭定时',
                            icon: const Icon(Icons.alarm_off),
                            onPressed: () => send('schedule', -1),
                          ),
                  ),
                  option(
                    Icons.accessibility_new,
                    '日常调度服务',
                    supported
                        ? '仅在任务中识别游戏及 QQ 画面并执行点按'
                        : '日常功能需要 Android 11 或以上',
                    'service',
                    end: enabled ? '已开启' : '未开启',
                  ),
                  option(
                    Icons.notifications_none,
                    '执行通知',
                    '任务暂停、完成及权限异常提醒',
                    'notify',
                    end: data['notify'] == true ? '已开启' : '未开启',
                  ),
                  SwitchListTile(
                    value: data['approved'] == true,
                    onChanged: (v) => send('approved', v),
                    title: const Text('复用已确认的 QQ 登录'),
                    subtitle: const Text(
                      '仅对已核对的三账号授权窗口启用。遇到新增授权仍暂停。',
                      style: TextStyle(fontSize: 12, color: _muted),
                    ),
                  ),
                ]),
                section([
                  option(
                    Icons.extension_outlined,
                    '日常技能包  v${data["version"] ?? 1}',
                    '停止任务后点此导入本地 JSON 文件',
                    'import',
                  ),
                  SwitchListTile(
                    value: data['usb'] == true,
                    onChanged: (v) => send('usb', v),
                    title: const Text('USB 联调'),
                    subtitle: const Text(
                      '允许已授权的电脑控制任务、取回脱敏诊断。联调后建议关闭。',
                      style: TextStyle(fontSize: 12, color: _muted),
                    ),
                  ),
                ]),
                if (logs.isNotEmpty)
                  section([
                    const ListTile(title: Text('最近记录')),
                    for (final line in logs)
                      Padding(
                        padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
                        child: Align(
                          alignment: Alignment.centerLeft,
                          child: Text(
                            line.toString(),
                            style: const TextStyle(color: _muted, fontSize: 12),
                          ),
                        ),
                      ),
                  ]),
                const Text(
                  '首次使用请确认三个 QQ 已登录，并在游戏内配置日常编排。陌生画面持续 30 秒将暂停。授权、支付和安全验证需要你处理。',
                  style: TextStyle(color: _muted, height: 1.6, fontSize: 13),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
