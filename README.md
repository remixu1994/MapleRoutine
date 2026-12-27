# MapleRoutine

MapleRoutine 是《冒险岛：枫之传说》的 Android 日常调度和脚本助手。手机负责识别界面、执行内置流程和保存示范，局域网中的 Hermes 可以通过 MCP 观察游戏、调用已开放的操作、复盘失败步骤。日常调度可独立运行，无需保持 USB 或 NAS 连接。

项目使用 Flutter 和 Kotlin。Git 仓库根目录就是 Flutter 项目。应用内部分入口沿用「枫岛活动助手」名称，联调版包名为 `cn.maple.maple_event_helper.lab`。

## 目标技术架构

按目标架构，Hermes 等 Agent 负责理解目标和规划复杂任务，脚本编排语义动作，Android 在已知页面间寻路、执行操作并验证结果。详见[职责划分与公会签到脚本](docs/Agent与Android职责及脚本设计.md)。[架构说明](docs/手机助手与Hermes架构设计.md)列出了现有能力和后续设计。

![MapleRoutine 目标技术架构](docs/images/architecture/technical-architecture.png)

[查看原图 · MapleRoutine 目标技术架构](docs/images/architecture/technical-architecture.png)

<details>
<summary>展开世界模型、游戏系统与日常助手流程三张图</summary>

![冒险岛世界模型的五个部分](docs/images/architecture/world-model.png)

[查看原图 · 冒险岛世界模型的五个部分](docs/images/architecture/world-model.png)

![角色、副本、装备、社交与资源系统](docs/images/architecture/game-systems.png)

[查看原图 · 角色、副本、装备、社交与资源系统](docs/images/architecture/game-systems.png)

![日常助手的组队检查、启动与完成路径](docs/images/architecture/daily-flow.png)

[查看原图 · 日常助手的组队检查、启动与完成路径](docs/images/architecture/daily-flow.png)

</details>

## 游戏世界模型与 Hermes

[世界模型的六个核心对象](docs/世界模型核心对象.md) 用 Scene、Element、Action、Transition、Fact 和 Goal 描述游戏操作图。退队案例展示如何根据新画面验证分支并更新事实。

[v6 世界模型演进方案](docs/v6世界模型演进方案.md) 介绍如何按领域拆分源文件、统一生成协议和文档，并为 Agent 提供按需查询。原生权限检查独立保留。

[World Model Studio 世界模型编辑器](docs/世界模型编辑器.md) 计划作为 App 内的独立工作室，复用 ScriptStudio 的示范能力。首选[人机协作录制](docs/世界模型编辑器.md#人机协作录制)。玩家演示，Android 记录操作前后的画面，多模态 AI 生成模型草稿，用户审阅有疑问的变化。

[下一阶段的开发顺序](docs/世界模型建设路线图.md#下一阶段的开发顺序) 从 Schema v7、场景与元素分离、事实管理和状态转换开始，随后建设录入、导航与 MCP 查询能力，最后接入 AI 辅助编辑、语义化脚本和任务规划与异常恢复。

[世界模型建设路线图](docs/世界模型建设路线图.md) 按 L1 看见到 L7 学习划分认知能力，列出 12 个模块的优先级和验收条件。首批围绕指定角色的日常任务，优先验证身份、组队、启动和完成状态。

[第一层 · Knowledge Model 游戏知识模型](docs/游戏知识模型.md) 介绍世界模型的五个部分，以及角色、副本、装备、社交和资源系统之间的关系。以怪物乐园为例，MapleRoutine 计划统一维护入场规则、资源消耗与奖励，让 Hermes 和其他 Agent 共用同一份知识。示例数值待按游戏版本核实。

[第二层 · State Model 游戏状态模型](docs/游戏状态模型.md) 说明 Agent 如何按账号和角色记录带时间与来源的观测。未读到的余额、未核对的任务和已过期的证据都允许保持未知。

[第三层 · UI Model 游戏界面模型](docs/游戏界面模型.md) 将页面和动作组织成有向图。日常助手流程展示如何验证动作结果，公会任务示例说明怎样区分已知、可识别和可执行。

[第四层 · Action 行为定义](tool/daily/ui_map.json) 可查阅现有动作的来源页面、预期结果和远程开放范围。

[第五层 · Goal Model 游戏目标模型](docs/游戏目标模型.md) 以「完成隐士今天的日常」说明如何按角色、游戏日和完成证据决定启动、等待或结束。

[maple-world 技能](skills/maple-world/SKILL.md) 指导 Agent 根据目标选择动作。[页面与按钮表](skills/maple-world/references/world.md) 由 [界面模型](tool/daily/ui_map.json) 生成。更新定义后运行 python tool/daily/export_world.py，重新构建 APK，并同步技能目录。新增远程动作还需修改原生 WorldGate 和 Dart 工具参数白名单。

MCP 的 get_world_model 返回静态定义。get_game_scene 返回当前场景、可申请动作 buttons、预期结果和只读的 visible_controls。右上角末位三横线是全部菜单（menu.open）。快捷栏和收藏可按账号编辑，滚动或切换账号后应重新观察。sample_section 标注采样时的分区，center 只用于核对。菜单类别设置在左下角，默认关闭菜单编组。开启时可查阅[七组入口清单](skills/maple-world/references/world.md#右侧菜单)。menu_options 页面返回 menu_grouping（on、off、unknown），仅供观察。菜单识别可用 `python tool/daily/menu_check.py` 离线验证。

控制会话中使用 click_button 提交 button_id 和该次观察的 frame_id。手机重新识别后才发出手势，随后需重新观察。帧限用一次且 30 秒过期，不能与 screenshot 的帧混用。日常启动按游戏编辑表执行。设置、退出账号只做知识登记。未训练的公会流程仅供复盘。

[菜单页面速查](skills/maple-world/references/menu-guide.md) 按七个分组记录入口、页面线索和可能的副作用。get_game_scene 的 page_guide 是经验说明，只有 buttons 列出的操作可以申请执行。页面不同、遮挡或缺少证据时重新观察。

## 一键启动日常

先进入角色主界面，再到「脚本中心 → 日常任务 → 一键启动日常」确认。需要 Android 14+、全屏横屏和日常调度无障碍服务。1.7.6 的一键启动支持短边至少 720 像素、宽高比 1.76 到 2.42 的画面。按高度缩放，分别定位左侧握手、右上菜单和居中弹窗，左右图标允许独立水平偏移。遇到黑边、界面缩放或按钮重排可能无法定位。定时多账号调度、录制回放和 MCP 仍沿用各自的尺寸检查。已组队时会点击「退出队伍」，看到未组队的三个按钮后才打开左侧日常助手，点击「每日任务&玩法」并核对启动弹窗。游戏按自己的编辑表执行，可能包含多个角色。此入口不切换 QQ，也不改动定时任务和录制示范。

顶部可停止脚本。每一步等待最多 30 秒，连续两帧匹配才点击。当退队弹窗正文匹配且本轮刚点击退队时，确认一次。其他确认框留给用户处理。发送启动确认后脚本结束，完成情况请看游戏内进度。

## 从哪里开始

| 目标 | 手机入口 | 使用方式 |
| --- | --- | --- |
| 执行日常 | 日常调度 | 设置三个 QQ 账号的角色归属、定时执行与解锁补跑，遇到需要确认的页面暂停 |
| [手机独立试录](docs/脚本中心.md#手机独立试录) | 脚本中心 → 进入游戏测试 | 实验功能，观察首指按下位置和前后画面，仅本机预览 |
| 录制公会流程 | 脚本中心 → 公会任务 | 逐步标记点击或直线滑动，保存后逐步确认回放，比较结果画面 |
| 排查脚本问题 | 脚本中心 → 提示与记录 | 开启执行记录，查看操作坐标、耗时和异常，按模块复盘 |
| 连接 Hermes | 首页 → MCP | 通过局域网 HTTPS 连接手机，支持只读观察、练习页自检和受限操作 |
| 参加守护星座 | 首页 → 守护星座 | 识别棋盘，优先规划清盘路线，预估得分，手划或点按连星 |

## 首次使用

1. 安装联调版 APK。基础应用要求 Android 8 及以上，日常调度要求 Android 11 及以上。窗口截图、示范和回放需要 Android 14 及以上。游戏识别以 Redmi Note 14 Pro+ 全屏横屏 2712 × 1220 和 1920 × 864 的布局为基准。
2. 在系统无障碍设置中开启「枫岛助手 · 日常调度」。使用日常通知或 MCP 时允许通知。点按连星另有独立的无障碍服务和屏幕捕获授权。
3. 初次运行日常前核对游戏内日常助手的任务顺序和账号绑定。遇到新增授权、安全验证、支付或无法判断的角色时请人工处理。未知画面持续 30 秒会暂停，符合条件时只保留经过处理的局部诊断图。
4. 录制示范时，点「标一步」后先标目标，再在游戏中实际操作一次。最后等画面稳定，点绿色「完成保存」。每个模块保留一条示范，最多 40 步。回放需要逐步确认，结果页匹配只说明画面相近。保存示范不会替换内置日常调度。

## Hermes 与手机协作

在手机 MCP 页开启连接。首次建议选择只读模式，按 [Hermes 接入说明](docs/Hermes接入.md) 配置 CA 和令牌。不要把令牌、私钥、账号截图或本机配置提交到 Git。退出助手或切换 Wi-Fi 后检查连接状态。

- 先用 `connection_status` 检查 NAS 连接模块，再用 `device_status` 检查手机前台、服务和本机任务状态。直连手机时只有后者。
- `open_app` 返回 `requested` 只代表发出了启动请求。等游戏进入前台后再调用 `screenshot` 或 `get_ui_tree`。只有最新截图中的合法目标可用于游戏点击，画面改变后要重新观察。
- 在脚本中心启用「记录执行过程」后，手机每类最多保存 160 条事件。用 `get_execution_history` 指定 `daily` 或 `guild` 可读取示范与最近 40 条事件。手势已派发不代表任务已经完成。
- 新版 NAS 连接模块将可识别的窗口拒绝原因作为 `ok=false` 返回。收到此结果请暂停操作，检查 `code` 和 `next`。只有实际收到图像才算截图成功。

### 从桌面启动游戏

手机开启「枫岛助手 · 日常调度」无障碍服务和允许操作的 MCP 会话后，按 Home 回到桌面即可。保留常驻通知和助手后台任务。在 Hermes 中先调用 `device_status`，确认 `background_launch=true`，再调用 `open_app`，参数为 `{"app":"maple"}`。返回 `foreground=true` 才表示已观察到游戏前台。若尚未确认，请稍后查询状态并检查系统的后台弹出界面权限，不要反复启动。

息屏或锁屏期间暂停操作，解锁后重新观察，旧截图不能继续用于手势。原会话仍有效时无需重开助手。点通知「立即断开」、移除助手任务、系统回收、重启或 Wi-Fi 地址变化会结束会话。后台连接不会自动解锁或在重启后自行开启。

## 截图排查

从 1.7.4 起，在手机 MCP 页打开「未识别画面只读预览」即可让 Hermes 观察加载页和未识别弹窗，已连接时也可直接切换。用 `device_status` 核对 `unknown_preview=true`。若没有该字段，请先检查手机上的助手版本。此开关默认关闭，仅本次有效。预览返回遮挡部分区域的图片及 `preview_only=true`，不提供 `frame_id` 或点击目标。识别到登录、选服、设置和协议页仍会暂停。未识别画面可能含个人信息，进入敏感页面前请断开。

| 返回结果 | 含义与处理 |
| --- | --- |
| `WINDOW_CHANGED` 或 `STALE_FRAME` | 窗口变化或截图过期。等待画面稳定后重新截图，禁止重放未确认的手势 |
| `SCENE_BLOCKED` | 系统已返回游戏画面，手机端场景策略拒绝了这次请求。核对登录、选服、设置或未支持的弹窗，无需重连 |
| `CAPTURE_FAILED` | 系统截图或图像处理失败。检查无障碍服务、系统错误码和窗口状态 |
| `WINDOW_SIZE` 或 `SCREEN_RATIO` | 退出分屏或小窗，检查横屏布局 |
| `LOCAL_BUSY` | 手机正在录制、回放或执行本机任务，先结束当前流程 |
| `DISCONNECTED` | 检查手机 MCP、家庭网络和证书，连接模块可用 `reconnect` 重新探测 |

## 开发与验证

在仓库根目录用 PowerShell 7 运行以下命令。需要 Flutter、Android SDK 和 JDK。日常流程校验使用 Gradle 下载的 Kotlin 工具，首次建议先完成 Android 构建。

```powershell
flutter pub get
flutter analyze
flutter test
flutter build apk --release
./tool/daily/check.ps1
dart tool/mcp_smoke.dart
dart tool/maple_tools.dart | Set-Content -LiteralPath build/maple-tools.json -Encoding utf8NoBOM
python -m unittest tool/test_maple_link.py
```

APK 位于 `build/app/outputs/flutter-apk/app-release.apk`。当前联调构建使用调试密钥签名。升级时保持相同包名和签名，避免卸载导致本机数据丢失。

| 目录 | 维护内容 |
| --- | --- |
| `lib/` | Flutter 页面、MCP 协议和 HTTPS 服务 |
| `android/app/src/main/kotlin/cn/maple/maple_event_helper/` | Android 无障碍、截图、动作校验、脚本执行及棋盘求解 |
| `assets/daily/` | 日常场景规则及识别特征 |
| `tool/` | ADB 联调工具、流程测试、NAS 连接模块与工具清单生成器 |

进一步阅读 [脚本中心](docs/脚本中心.md) · [手机助手与 Hermes 架构设计](docs/手机助手与Hermes架构设计.md) · [守护星座使用与历史回归记录](docs/守护星座.md)
