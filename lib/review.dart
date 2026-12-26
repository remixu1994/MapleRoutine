import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'main.dart' show channel, mint, muted, gold;

enum _Pick { idle, first, last, nine }

String _scoreText(Map data) {
  final int points = data['total'];
  final int bonus = data['bonus'];
  if (data['overtime'] == true) {
    return '连线 $points 分，按当前速度可能超时，未计时间奖励。';
  }
  if (bonus >= 0) {
    return '预计 ${points + bonus} 分（连线 $points + 时间奖励 $bonus）。按开局 90 秒估算，实际以游戏结算为准。';
  }
  if (data['clears'] == true) {
    return '剩余连线 $points 分。中途截图不估算余时，清盘后每剩 1 秒另加 1 分。';
  }
  return '连线 $points 分，未计时间奖励。';
}

class Review extends StatefulWidget {
  final Map initial;
  const Review({super.key, required this.initial});
  @override
  State<Review> createState() => _ReviewState();
}

class _ReviewState extends State<Review> {
  late Map data = widget.initial;
  _Pick mode = _Pick.idle;
  Offset? first;
  bool busy = false;
  List<double> get grid => List<double>.from(data['grid']);
  List<int> get board => List<int>.from(data['board']);
  List<int> get cells => List<int>.from(data['cells']);

  @override
  void dispose() {
    channel.invokeMethod('releasePhoto');
    super.dispose();
  }

  void info(String msg) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
  Future<void> select(Offset point) async {
    if (busy || mode == _Pick.idle) return;
    if (mode == _Pick.first) {
      setState(() {
        first = point;
        mode = _Pick.last;
      });
      return;
    }
    setState(() => busy = true);
    try {
      Map? update;
      if (mode == _Pick.last) {
        final a = first!;
        final dx = (point.dx - a.dx) / 12, dy = (point.dy - a.dy) / 9;
        if (dx <= 0 || dy <= 0 || (dx * data['ratio'] / dy - 1).abs() > .15) {
          info('请按顺序点击两个角的星星中心');
          return;
        }
        update = await channel.invokeMapMethod('calibrate', {
          'grid': [a.dx, a.dy, dx, dy],
        });
      } else {
        final x = ((point.dx - grid[0]) / grid[2]).round();
        final y = ((point.dy - grid[1]) / grid[3]).round();
        if (x < 0 || x > 12 || y < 0 || y > 9) {
          info('请点击棋盘内的星星');
          return;
        }
        final agree = await showDialog<bool>(
          context: context,
          builder: (ctx) => AlertDialog(
            title: const Text('补录数字 9'),
            content: Text('确认第 ${y + 1} 行、第 ${x + 1} 列是清晰的 9 吗？'),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(ctx, false),
                child: const Text('取消'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(ctx, true),
                child: const Text('确认'),
              ),
            ],
          ),
        );
        if (agree != true || !mounted) return;
        update = await channel.invokeMapMethod('nine', {'index': y * 13 + x});
      }
      if (mounted && update != null) {
        setState(() => data = {...data, ...?update});
        info(mode == _Pick.last ? '已保存校准' : '已保存数字 9 样本');
      }
    } on PlatformException catch (e) {
      if (mounted) info(e.message ?? '请重新选择');
    } finally {
      if (mounted) {
        setState(() {
          mode = _Pick.idle;
          first = null;
          busy = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final b = board;
    final path = cells;
    final message = switch (mode) {
      _Pick.first => '点击截图中左上第一颗星的中心',
      _Pick.last => '点击右下最后一颗星的中心',
      _Pick.nine => '点击截图中一颗清晰的数字 9',
      _Pick.idle =>
        data['visible'] != true
            ? '未定位到棋盘，请手动校准'
            : data['blocked'] == true
            ? '倒计时遮挡中，仅预览可见区域的路径'
            : '已识别 ${b.where((n) => n > 0).length} 颗星 · ${b.where((n) => n < 0).length} 格未知',
    };
    return Scaffold(
      appBar: AppBar(title: const Text('截图识别')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(14, 8, 14, 24),
          children: [
            Text(message, style: const TextStyle(color: gold)),
            const SizedBox(height: 12),
            AspectRatio(
              aspectRatio: data['ratio'],
              child: LayoutBuilder(
                builder: (context, c) => InteractiveViewer(
                  maxScale: 6,
                  child: GestureDetector(
                    onTapUp: (e) => select(
                      Offset(
                        e.localPosition.dx / c.maxWidth,
                        e.localPosition.dy / c.maxHeight,
                      ),
                    ),
                    child: CustomPaint(
                      foregroundPainter: _RoutePainter(
                        grid,
                        mode == _Pick.idle ? path : [],
                        first,
                      ),
                      child: Image.memory(data['image'], fit: BoxFit.fill),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 8),
            const Text(
              '双指放大查看，单指移动截图',
              style: TextStyle(color: muted, fontSize: 12),
            ),
            const SizedBox(height: 12),
            if (busy) const LinearProgressIndicator(),
            if (mode == _Pick.idle)
              Wrap(
                spacing: 12,
                children: [
                  OutlinedButton.icon(
                    onPressed: () => setState(() => mode = _Pick.first),
                    icon: const Icon(Icons.crop_free),
                    label: const Text('两点校准'),
                  ),
                  OutlinedButton(
                    onPressed: data['visible'] == true
                        ? () => setState(() => mode = _Pick.nine)
                        : null,
                    child: const Text('补录数字 9'),
                  ),
                ],
              )
            else
              TextButton(
                onPressed: busy
                    ? null
                    : () => setState(() {
                        mode = _Pick.idle;
                        first = null;
                      }),
                child: const Text('取消选择'),
              ),
            const SizedBox(height: 16),
            Text(
              path.isEmpty
                  ? '暂无可用路径'
                  : '${path.map((i) => b[i]).join(' + ')} = 10    ·    +${data['score']} 分',
              style: const TextStyle(
                color: mint,
                fontWeight: FontWeight.w700,
                fontSize: 18,
              ),
            ),
            const SizedBox(height: 12),
            if (data['visible'] == true && data['blocked'] != true) ...[
              Text(
                "${data['clearLabel']} · 覆盖 ${data['covered']}/${data['stars']} 格 · ${data['steps']} 步",
                style: TextStyle(
                  color: data['clears'] == true ? mint : gold,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 6),
              Text(_scoreText(data), style: const TextStyle(color: muted)),
              const SizedBox(height: 12),
            ],
            for (int y = 0; y < 10; y++)
              Row(
                children: [
                  for (int i = y * 13; i < y * 13 + 13; i++)
                    Expanded(
                      child: Container(
                        margin: const EdgeInsets.all(1),
                        padding: const EdgeInsets.symmetric(vertical: 4),
                        decoration: BoxDecoration(
                          color: path.contains(i)
                              ? mint
                              : const Color(0xff262749),
                          borderRadius: BorderRadius.circular(4),
                        ),
                        child: Text(
                          b[i] < 0
                              ? '?'
                              : b[i] == 0
                              ? '·'
                              : '${b[i]}',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: path.contains(i)
                                ? Colors.black
                                : b[i] < 0
                                ? gold
                                : Colors.white,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            const SizedBox(height: 12),
            const Text(
              '问号代表未确认的格子，圆点代表空位。校准结果会用于相同屏幕比例的游戏画面。',
              style: TextStyle(color: muted, height: 1.5),
            ),
          ],
        ),
      ),
    );
  }
}

class _RoutePainter extends CustomPainter {
  final List<double> g;
  final List<int> path;
  final Offset? marker;
  _RoutePainter(this.g, this.path, this.marker);
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..strokeWidth = (size.width * .004).clamp(1.5, 4)
      ..style = PaintingStyle.stroke
      ..color = mint;
    if (marker != null) {
      canvas.drawCircle(
        Offset(marker!.dx * size.width, marker!.dy * size.height),
        size.width * .015,
        p,
      );
    }
    Offset? prev;
    for (final i in path) {
      final pos = Offset(
        (g[0] + (i % 13) * g[2]) * size.width,
        (g[1] + (i ~/ 13) * g[3]) * size.height,
      );
      final r = g[2] * size.width * .31;
      if (prev != null) {
        final dir = (pos - prev) / (pos - prev).distance;
        p.color = gold;
        canvas.drawLine(prev + dir * r, pos - dir * r, p);
      }
      p.color = i == path.first
          ? mint
          : i == path.last
          ? Colors.redAccent
          : gold;
      canvas.drawCircle(pos, r, p);
      prev = pos;
    }
  }

  @override
  bool shouldRepaint(_RoutePainter oldDelegate) => true;
}
