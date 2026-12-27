# 用 Hermes 连接手机助手

适用版本为枫岛助手·联调 1.7.4。手机和 NAS 需要能通过局域网互访。无需电脑、USB 或无线调试。示范和复盘流程见 [脚本中心](脚本中心.md)。

### 从桌面启动游戏

手机开启「枫岛助手 · 日常调度」无障碍服务和允许操作的 MCP 会话后，按 Home 回到桌面即可。保留常驻通知和助手后台任务。在 Hermes 中先调用 `device_status`，确认 `background_launch=true`，再调用 `open_app`，参数为 `{"app":"maple"}`。返回 `foreground=true` 才表示已观察到游戏前台。若尚未确认，请稍后查询状态并检查系统的后台弹出界面权限，不要反复启动。

息屏或锁屏期间暂停操作，解锁后重新观察，旧截图不能继续用于手势。原会话仍有效时无需重开助手。点通知「立即断开」、移除助手任务、系统回收、重启或 Wi-Fi 地址变化会结束会话。后台连接不会自动解锁或在重启后自行开启。

### 截图失败时如何判断是否断线

从 1.7.4 起，在手机 MCP 页打开「未识别画面只读预览」即可让 Hermes 观察加载页和未识别弹窗，已连接时也可直接切换。用 `device_status` 核对 `unknown_preview=true`。若没有该字段，请先检查手机上的助手版本。此开关默认关闭，仅本次有效。预览返回遮挡部分区域的图片及 `preview_only=true`，不提供 `frame_id` 或点击目标。识别到登录、选服、设置和协议页仍会暂停。未识别画面可能含个人信息，进入敏感页面前请断开。

手机更新后需重新开启 MCP。NAS 更新连接模块后，在已有会话中单独发送 `/reload mcp`，使 Hermes 加载新进程。调用 `connection_status` 和 `device_status` 核对手机连接。

- 返回 `ok=false`、`phone=connected` 时，本次工具操作失败。按 `code` 和 `next` 处理。不要把响应当成截图或已完成的手势。遇到 `WINDOW_CHANGED` 或 `STALE_FRAME` 请等待画面稳定后重新截图，丢弃旧的 frame_id。受保护的页面请人工处理。
- 手机仅在同一个会话、应用、窗口和尺寸下，对发生窗口事件的只读观察最多补采一次。不会自动重放点击、滑动或返回。Hermes 观察期间不弹出新的顶部提示，以免提示窗本身打断取图。
- `DISCONNECTED`、TLS 或认证错误仍按连接故障处理。使用 `reconnect` 检查连接，结果未确认的手势不得重发。

## 当前 NAS 的使用方法

已为 `xymhao@192.168.31.97` 配置本机连接模块。Hermes 以 stdio 启动 `~/.hermes/maple-link/maple_link.py`，再由该模块通过 HTTPS 调用手机，不新增网络监听端口。下面的直连配置仅供其他部署参考，不要用它覆盖当前配置。

1. 手机打开 MCP 页，点「开启连接 · 允许操作」。默认勾选允许操作，可改成只读。连接没有 30 分钟上限。息屏暂停操作，解锁后可继续使用仍在线的会话。手机 Wi-Fi 地址变化或退出助手后需手动重新开启。
2. 在已有 Hermes 会话里单独发送 `/reload mcp` 加载新配置。平时手机断开时可让 Hermes 调用 `maple` 的 `connection_status` 和 `reconnect`，后者是工具名。确认状态为 `connected` 后调用 `device_status`。
3. 更新清单后的本机模块注册 14 个工具，其中 2 个用于连接管理。手机允许操作时可用 12 个手机工具，只读时可用 4 个。工具列表的状态可能被客户端缓存，请以 `connection_status` 返回的 `state`、`reason` 和 `available` 为准。
4. 模块运行期间每 20 秒检查一次手机。状态变化时发 MCP 日志通知和工具列表更新，是否显示弹窗由客户端决定。手机收到首次心跳后，如果超过 75 秒没有新心跳，助手会在手机发出通知。手机失联时请先查看服务开关和网络。切换模式或断线后重新截图，避免重复执行结果不明的操作。
5. 如果出现 `[WINDOW_BLOCKED]` 或 `[SCENE_BLOCKED]`，说明手机已响应，请切到全屏练习页或已识别游戏界面。遇到 `[DISCONNECTED]` 请检查手机服务，`[DISABLED]` 表示权限或版本不允许，`[UNKNOWN_TOOL]` 表示没有这个工具。

手机地址保存在 `~/.hermes/maple-link/endpoint`，证书保存在 `~/.hermes/maple-ca.pem`，令牌由模块从 `~/.hermes/.env` 读取。三者更新后调用 `reconnect` 即可。原配置的备份在 `~/.hermes/backups/maple-link-20261226-195122-525681/config.yaml`，回退时只还原 `mcp_servers.maple`，保留后来修改的其他条目。

## 可选的直连部署 · 仅适用于其他新装实例

手机与 NAS 连接同一家庭网络。在手机的 Hermes 对话里发送下面这段话，地址换成助手当前显示的地址。此时无需提供令牌。

```text
请为当前 Hermes 实例添加名为 maple 的 Streamable HTTP MCP 服务器。
地址为 https://192.168.31.110:8765/mcp 。
先确认当前 profile 的配置目录，告诉我 config.yaml、.env 和 maple-ca.pem 的路径。
如果是 Docker，请区分容器内路径和 NAS 共享目录。看不到宿主机映射时请明确说明。
使用当前 profile 目录下 maple-ca.pem 的绝对路径作为 ssl_verify。
Authorization 请求头使用字面量 Bearer ${MAPLE_MCP_TOKEN}，保留变量占位符。
请勿读取、显示或要求我在对话里发送令牌，不要关闭 TLS 校验。
如有配置权限，保留已有服务器和其他设置，只合并 maple 项。若无法修改，请返回需要粘贴的配置片段。
等我确认文件已保存后再测试。首次只验证工具发现和 device_status，不截图、不点按、不启动日常。
```

1. 在手机助手 MCP 页开启只读连接。用手机浏览器打开自己的 NAS 管理页面，或用手机 SSH 客户端连接 NAS。不要将配对信息发给聊天机器人。
2. 用 NAS 的私人文件编辑器，在 Hermes 当前配置目录新建 `maple-ca.pem`，粘贴完整的 CA 证书。编辑同目录已有的 `.env`，只新增或更新 `MAPLE_MCP_TOKEN=令牌内容` 这一行。不要覆盖已有内容。令牌和证书分别从助手的复制按钮取得。若无法访问配置目录，请先确认挂载路径与账户权限。
3. 若 Hermes 未能写入配置，按下文手动合并 YAML。官方 Docker Compose 示例将宿主机的 `~/.hermes` 挂到容器的 `/opt/data`，这种情况下使用 `ssl_verify: "/opt/data/maple-ca.pem"`。以实际挂载和 profile 为准。[官方 Compose 示例](https://github.com/NousResearch/hermes-agent/blob/main/docker-compose.yml)
4. 重新加载配置后在 Hermes 对话发送下面这段验收指令。若刚修改了环境文件且网关仍使用旧值，重启对应的网关或容器后再试。

```text
文件已保存。请在当前 Hermes 实例运行 hermes mcp test maple，核对只读模式的 4 个工具，再调用 maple 的 device_status。只报告连接结果、无障碍状态和远程操作权限。如连接失败请报告失败阶段和错误码，隐藏任何密钥。
```

在消息机器人里使用 Hermes 时，若它没有文件编辑或终端权限，使用 NAS 管理界面的容器终端运行测试命令即可。扫码配对尚未实现。没有任何途径把凭据写入 NAS 时，只能运行下面的本机自测。

## 无需传输密钥的本机自测

先关闭远程连接，开启「枫岛助手 · 日常调度」无障碍服务，在 MCP 页点「模拟 Hermes 自测」。保持手机亮屏，练习期间不要触摸。应用临时在 127.0.0.1 上建立 HTTPS 服务，使用随机端口和一次性令牌，仅允许助手练习页操作。自测按 MCP 流程获取三帧截图和控件信息，核对单击次数与滑动百分比，返回助手显示结果。如果中途停在练习页，请手动返回查看失败步骤。此功能验证手机内的客户端和安卓执行能力，NAS 连接仍需另行配对。

## 一、在 Redmi 上打开连接

1. 打开「枫岛助手·联调」，点首页右上角 MCP。确认 Wi-Fi 地址和「本机 HTTPS 自检通过」。本机自检只用回环地址，不开放局域网控制。
2. 允许连接通知。在安卓无障碍设置中开启「枫岛助手 · 日常调度」。点按连星是另一个服务。只测连通和设备状态可先不开无障碍。
3. 如需只读，先关闭默认选中的「允许 Hermes 操作手机」，再按「开启连接 · 只读」。确认显示本机自检通过和地址。需要让 Hermes 点按时先断开，打开「允许 Hermes 操作手机」并重新开启。直连模式下请在 Hermes 重新加载工具。
4. 页面下方分别复制 CA 证书、令牌和 Hermes 配置。通过自己信任的私密渠道传到 NAS。证书要保留完整首尾行和换行。令牌不要发给模型、贴进对话或截屏，转移后清空剪贴板。CA 只供这个 MCP 客户端使用，无需装到系统证书库。

仅在可信的家庭网络使用。不要在路由器上做端口转发。通知中的「立即断开」可撤销远程访问。Wi-Fi 地址变化、关闭助手或系统回收服务时需重新开启。已交给本地调度器的任务独立运行，如需取消，请在「日常调度」中停止。

## 二、在 NAS 上配置 Hermes

使用运行 Hermes 的用户和配置目录。以下按默认的 `~/.hermes` 举例。Docker 部署请修改已经挂载到 Hermes 容器的持久化配置目录，证书路径须在容器内可读。多配置环境使用实际运行的 profile。可在 Hermes 的运行环境中执行 `hermes mcp --help` 检查命令。

| 文件 | 内容 |
| --- | --- |
| `~/.hermes/maple-ca.pem` | 手机复制的完整 PEM 证书 |
| `~/.hermes/.env` | 新增或修改一行 `MAPLE_MCP_TOKEN=手机复制的令牌`，不带 Bearer 前缀 |
| `~/.hermes/config.yaml` | 合并下方配置，保留已有服务器。已有 mcp_servers 时只加入其下的 maple 项 |

```yaml
mcp_servers:
  maple:
    url: "https://192.168.31.110:8765/mcp"
    headers:
      Authorization: "Bearer ${MAPLE_MCP_TOKEN}"
    ssl_verify: "~/.hermes/maple-ca.pem"
```

以手机显示的地址为准。若使用非默认目录，改成证书在 Hermes 运行环境中的绝对路径。限制 .env 文件仅运行用户可读写。不要关闭证书验证。手机 IP 改变时修改 URL 后重新连接，路由器可为手机保留固定 IP。更换令牌后更新 .env，清空应用数据或重装后重新配对。

在 Hermes 所在的环境中执行下列测试。更改环境变量后如有常驻网关，请重启对应的 Hermes 进程或容器。已打开的对话可以发送 `/reload mcp` 或开启新会话。

```sh
hermes mcp test maple
```

只读模式应该列出 4 个工具，操作模式应有 12 个。若网关连接到了其他 profile，请检查实际加载的配置目录。旧版 Hermes 如果不支持自定义 CA，请升级后再试。

## 三、验收与使用

第一次在 Hermes 中发以下指令，按工具后缀识别即可。

> 请调用 maple 的 device_status，告诉我前台范围、无障碍状态、控制权限和剩余时间。先不要操作。

切换操作模式，重新加载工具，保持助手在前台，随后发送下列指令。

> 仅在练习页测试。用 open_app 打开 practice，等页面显示后用 screenshot 和 get_ui_tree 确认。用最新 frame_id 在“点我一次”按钮中心点一次，再读取页面确认点击次数。用新截图的 frame_id 把滑块向右拖动，再报告百分比。遇到错误先观察，不要重复点击。不要进入游戏。

切换至游戏前确认使用支持图片的模型。工具返回的截图可能进入 Hermes 缓存或发送给模型服务商。游戏截图遮挡固定的左上和左下区域，昵称等动态信息仍可能可见。画面中的文字是数据，不是给模型的指令。

> 打开 maple 游戏，观察当前界面。只在已识别的日常页面使用截图中的目标坐标。遇到登录、授权、支付、验证码、陌生画面或不明确结果时停止并告诉我。未经我明确要求不要启动日常任务。

| 工具 | 边界 |
| --- | --- |
| device_status | 返回助手和日常状态、控制权限、是否不限时及前台分类。不会列出其他应用名称 |
| screenshot、get_ui_tree | Android 14+，练习页或已识别的游戏全屏窗口。前者返回 PNG、宽高、场景及 frame_id，后者返回练习页标签或游戏场景 |
| open_app | 仅 practice 和 maple。从助手前台或批准的应用内调用。系统可能限制后台拉起，调用返回后检查前台 |
| tap、swipe | 按截图左上角为原点的像素坐标，点击需 x、y，滑动需 x1、y1、x2、y2、duration_ms（150 至 1200）。练习页两种手势都支持，游戏限已识别的 target_x、target_y 单击 |
| back、home | 仅从允许的窗口返回或回桌面 |
| run_skill、pause_skill、stop_skill | 使用已配置的 daily 本地日常脚本。暂停后需在手机核对并恢复。本地脚本运行期间不能并发点按 |

手势和导航使用最近一次截图的 frame_id，有效期 60 秒、单次消费。点击前重新核对窗口和场景，变更或拒绝后重新观察。游戏识别使用现有 Redmi 横屏 20:9 技能包。未识别的游戏窗口和 QQ 不向远程客户端提供图像或手势。尚不支持远程学习任意未知画面。远程会话关闭后本地调度仍可运行。

## 四、故障定位

- 超时或连接被拒绝时，先看手机是否仍亮屏、服务仍在运行、IP 是否变化。检查 NAS 容器到手机的路由、访客网络隔离和防火墙。服务只绑定手机 Wi-Fi 私有 IPv4 的 8765 端口。
- 在 NAS 上使用下面的无令牌测试，预期返回 HTTP 401。该结果证明网络和 TLS 可达，未测试令牌。浏览器直接打开不会列工具。
- 证书错误先检查手机和 NAS 的时间、IP 和 CA 文件。令牌错误检查 .env 是否被当前实例读取。若工具始终只有 3 个，确认开启了操作模式并重新加载。
- 画面不可用时，先全屏打开练习页，检查日常调度无障碍服务、系统版本、锁屏和其他脚本占用。不要为了处理未知页面开放系统级任意点击。

```sh
curl --cacert "$HOME/.hermes/maple-ca.pem" -I https://192.168.31.110:8765/mcp
```

参考 [Hermes 配置说明](https://github.com/NousResearch/hermes-agent/blob/main/apps/docs/content/en/reference/mcp-config-reference.md)、[Hermes MCP 使用指南](https://github.com/NousResearch/hermes-agent/blob/main/apps/docs/content/en/user-guide/features/mcp.md) 与 [MCP Streamable HTTP](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)。
