# 当前进度

更新于 2026-11-25

## 已完成

项目从零搭建完毕，全部功能代码已实现并通过测试。

| 模块 | 文件 | 状态 |
|---|---|---|
| 工程骨架 | `build.gradle.kts` / `settings.gradle.kts` / `scripts/` | ✅ Gradle 8.14.2 + AGP 8.11.0 + Kotlin 2.2.0 |
| 数据模型 | `model/GotifyModels.kt` | ✅ 含 extras 畸形容错 |
| 配置 | `data/AppSettings.kt` | ✅ DataStore |
| REST | `net/GotifyClient.kt` | ✅ 含回翻分页补拉 |
| 消息仓库 | `data/MessageStore.kt` | ✅ 去重/降序/200 条上限 |
| 唯一数据源 | `data/GotifyRepository.kt` | ✅ 含通知基线逻辑 |
| 长连接 | `service/WebSocketConnection.kt` | ✅ 移植官方保活 |
| 前台服务 | `service/WebSocketService.kt` | ✅ 含网络回调、开机自启 |
| 通知 | `notify/NotificationService.kt` | ✅ 四档优先级渠道 |
| Markdown | `ui/MarkdownRenderer.kt` | ✅ 自写解析器 |
| 界面 | `ui/*Screen.kt` | ✅ 列表 / 详情 / 设置 |
| 发布 | `.github/workflows/release.yml` | ✅ 打 tag 出签名 APK，已试跑验证（见 ADR-A009） |
| 门禁 | `.github/workflows/check.yml` | ✅ 推分支与 PR 跑 `gradlew build` |

规模：2065 行 Kotlin + 56 行资源 XML（**无 layout 文件**，界面全部 Compose）+ 693 行测试。
对比官方 `gotify/android` 约 12500 行且零测试。

## 近期调整（2026-11-25）

### 修复：断线后不自动重连、手动重连也连不上（ADR-A011）

根因与修复：

- 握手没有超时，网络切换时会永久停在 CONNECTING，屏蔽所有重连入口 → 加 30 秒 `callTimeout`
- 服务端主动关闭要 1-2 分钟才感知 → `onClosing` 回 close
- 网络切换后的僵尸连接 → 默认网络变化时强制重建
- 手动重连后旧连接对象残留、并发建连 → 建连串行化并先置空
- 退避期间打开应用不重试、断开后首页仍显示「已连接」 → 均已修

模拟器 + 本地服务端实测：服务端重启后 1 分钟内自动恢复；`docker pause`（握手挂起）
30 秒超时进入退避、恢复后自动重连；退避中点刷新约 2 秒连上；关闭再打开移动数据后
24ms 内在新网络上重建；重连后实时推送与系统通知正常。

### UI 优化（由 Gemini Neon 完成，已合入并上机目检）

首页顶栏加连接状态圆点与未读计数，断线时顶部出现带「重试」的提示条；消息行重排
（应用名/时间同行、未读底纹、紧急徽章、摘要去空行）；详情页完整标题 + 应用/优先级徽章 +
可选中正文；设置页分组、Token 显示/隐藏、测试结果提示条、键盘不遮挡保存按钮；
Android 12 以下改用与图标协调的蓝灰配色，修正浅色模式状态栏图标发白。
`docs/screenshots/` 已按新界面重拍。

### 修复：首次安装未配置时首页一直显示「正在连接」

未配置时 `WebSocketService` 不会启动，没人把状态从初始的 `Checking` 推进到 `Unconfigured`，
首页永远停在「正在连接服务器…」，新的「前往设置」引导也出不来。现在 `MainActivity`
在未配置时调一次 `repository.refresh()`（未配置分支只发布状态、不发请求）。

## 近期调整（2026-08-14）

- 首页顶栏只显示「已连接」，不再带用户名。`ConnectionState.Connected` 随之改为 `data object`，
  Token 校验仍旧调用 `/current/user`，只是不把用户名带进 UI（设置页的「测试连接」不受影响）。
- 列表行时间统一到分钟精度：一小时内「刚刚 / xx 分钟前」，今天「HH:mm」，
  今年「MM-dd HH:mm」，跨年「yyyy-MM-dd HH:mm」。原先跨天只显示 `MM-dd`，看不到时分。
- **修正时区错误**：`date` 带的是服务端自己的偏移（官方镜像默认 UTC），原先直接
  格式化 `OffsetDateTime`，等于把服务器墙上时间当本地时间显示，东八区会慢 8 小时。
  现在统一 `atZoneSameInstant(ZoneId.systemDefault())` 后再格式化，列表与详情页都受影响。
  精确到分钟之前这个偏差只在跨日边界露头，所以一直没被发现。

## 测试

共 67 个用例，全部通过。

```bash
scripts/test.sh    # 62 个执行通过，5 个集成测试自动跳过（未设 GOTIFY_E2E）
scripts/e2e.sh     # 那 5 个集成测试打真实本地 Gotify 服务端，全部通过
```

集成测试实测通过的项：取当前用户、拉取应用列表、消息按 id 降序、
新推送消息能被回翻补拉取到、**WebSocket 能连上并收到实时推送**（含 Markdown 摘要在真实数据上正确）。

Markdown 渲染器移植了 mac 版 `MarkdownRenderingTests.swift` 的全部用例并全部通过，
包括几个棘手边界：`snake_case_name` 不被误判为斜体、链接 URL 内含括号不截断、
围栏代码块内不解析、ATX 闭合井号剥除但不误伤 `C#`。

## 端到端验证（已完成）

在无头模拟器（AVD `gotify_test`，Android 16 / API 36 / arm64）上对接本地 Gotify 服务端实测通过：

| 验证项 | 结果 |
|---|---|
| 应用启动与 Compose 渲染 | ✅ 列表、详情、设置三页正常 |
| `POST_NOTIFICATIONS` 权限流程 | ✅ 首次启动正确弹窗 |
| 设置页与 DataStore 读写 | ✅ 地址预填、Token 遮罩、保存生效 |
| 测试连接 | ✅ 显示「✓ 已连接：admin」 |
| 前台服务 | ✅ `isForeground=true`，`types=0x40000000`(SPECIAL_USE) |
| REST 首屏加载 | ✅ 消息按 id 降序，应用名、相对时间、优先级色条正确 |
| WebSocket 实时接收 | ✅ 推送后即刻出现在列表顶部 |
| 系统通知 | ✅ `channel=gotify_msg_high`、`importance=4`（priority=8 正确映射） |
| 通知正文剥 Markdown | ✅ `**服务器** \`web-01\` … [详情](https://a.com/x_(y))` → `服务器 web-01 磁盘使用率 详情` |
| 详情页 Markdown 渲染 | ✅ 加粗生效，元信息完整 |
| 全部已读水位线 | ✅ 红点全消、标题字重回落、按钮正确置灰 |
| 崩溃日志 | ✅ 无 |

**实测修正了一处文档说法**：前台通知虽声明 `IMPORTANCE_MIN`，但系统强制提升到
`IMPORTANCE_LOW`（dumpsys 显示 importance=2），状态栏仍有常驻图标，应用无法绕过。
不过它确实被归入通知栏的 Silent 静默分区，与消息通知分开（见 `docs/screenshots/05-notifications.png`）。

截图存于 `docs/screenshots/`，均为模拟器实测（2026-11-25 按新界面重拍，状态栏用系统 demo 模式）。
截图中的消息全部来自本地 Gotify 服务端上专门新建的 demo 用户，内容为中性示例
（CI / 备份 / 服务器监控）。注意本机 `127.0.0.1:18080` 被其它项目占用，
模拟器实际经宿主机局域网 IP 连接，设置页截图中的地址是未保存的草稿值。

## 尚未验证

- **开机自启**（`BootCompletedReceiver`）——需重启设备
- **Doze 与厂商 ROM 下的长时间保活**——模拟器验不准，必须真机放置数小时
- 通知声音与震动的实际效果（无头模拟器无音频）

## 已知限制

- **Doze 与厂商 ROM 的保活行为模拟器验不准**，必须真机长时间放置验证（这是 Android 的固有问题，
  官方客户端同样存在，见 ADR-A002）
- Markdown 链接目前只有视觉样式（颜色 + 下划线），**点击无法打开浏览器**
- 行内强调用「就近配对」简化规则，intraword 强调的边缘行为可能与 mac 版有细微差异（ADR-A005）
- 不支持表格、图片、HTML（按字面量显示）
- 单服务器，无多账号切换
- 签名 keystore 只存在于开发机 `~/.keystores/gotify-android/`，**必须自行异地备份**：
  丢失后老用户无法覆盖升级，只能改包名重发

## 下一步

1. 真机验证 Doze 下的保活表现与开机自启（需用户操作）；Doze 中 `setExact` 会被推迟，
   若真机上息屏久了仍明显掉线，再评估 `setExactAndAllowWhileIdle`（见 ADR-A011）
2. 视情况补：Markdown 链接可点击

## 环境备忘

本机网络有个坑（已在 ADR-A008 记录并由 `scripts/env.sh` 处理）：
`maven.google.com` 直连与代理均不通，走阿里云镜像；
`dl.google.com` 恰好相反，直连正常但走 7897 代理失败。
因此**务必用 `scripts/*.sh` 而不是直接 `./gradlew`**。
