# CLAUDE.md

本文件为 Claude Code（claude.ai/code）在本仓库工作时提供指引。

## 项目概况

Gotify Android 是 [gotify-mac](../gotify-mac) 的安卓版：一个极简的 Gotify 原生客户端
（Kotlin + Jetpack Compose）。功能对齐 mac 版，而非对齐官方 `gotify/android`——
官方版约 12500 行且塞了 OIDC 登录、mTLS、日志页、分享推送、图片加载等我们不需要的功能。

本项目约 1900 行 Kotlin，零布局 XML，62 个单元测试（另有 5 个 e2e）。
**保活部分是移植官方实现的**（ADR-A002），其余独立编写。

实际进度以 `docs/CURRENT_STATE.md` 为准。

## 常用命令

**必须通过 `scripts/` 调用，不要直接跑 `./gradlew`**——本机代理环境变量会让 Gradle
下载 SDK 组件时 SSL 握手失败，脚本已封装环境（见 ADR-A008）。

```bash
scripts/build.sh              # 构建 debug APK
scripts/test.sh               # JVM 单元测试（不需要设备）
scripts/emulator.sh           # 启动无头模拟器
scripts/install.sh            # 构建并安装到已连接设备
source scripts/env.sh         # 只引入环境（JAVA_HOME/ANDROID_HOME/清代理）

# 本地 Gotify 服务端（复用 mac 版的 compose 文件）
docker compose -f ../gotify-mac/deploy/gotify/docker-compose.yml up -d
```

模拟器访问宿主机必须用 `10.0.2.2:18080`，不是 `127.0.0.1`（那是模拟器自己）。

## 必读文档

1. `docs/ARCHITECTURE.md` — 数据流、模块边界、两处必须保留的精妙设计
2. `docs/DECISIONS.md` — ADR（A001-A008 为 Android 特有，另继承 mac 版若干条）
3. `docs/CURRENT_STATE.md` — 当前进度、已知问题、下一步

代码与文档不一致时以代码为准，并在结果中说明差异。

## 关键约束

- **保活代码不要"优化"**（`service/WebSocketConnection.kt`、`WebSocketService.kt`）。
  `readTimeout(0)`、`pingInterval(1分钟)`、`AlarmManager.setExact(RTC_WAKEUP)`、
  `START_STICKY` 都是 Android 平台税，且单元测试覆盖不到，改错了要跑几天才暴露。
- **通知基线逻辑不要简化**（`GotifyRepository` 的 `notifyBaseline` /
  `pendingStreamNotifyIDs`）。它解决的是真实发生过的漏通知/重复通知，见 ARCHITECTURE.md。
- UI 只观察 `GotifyRepository.state`，不直接发请求、不直接读 Token。
- 新增第三方生产依赖前必须先征得用户确认。当前生产依赖只有：
  OkHttp、kotlinx-serialization、Compose、DataStore。

## 代码布局

- `app/src/main/kotlin/com/lin/gotify/`
  - `GotifyApp.kt` — Application，持有 settings/notifier/repository 单例
  - `model/GotifyModels.kt` — JSON 模型；`extras` 必须是 `JsonElement` 而非 `JsonObject`
  - `data/` — `AppSettings`(DataStore)、`MessageStore`(纯逻辑)、`GotifyRepository`(唯一数据源)
  - `net/GotifyClient.kt` — REST，含 `messagesNewer` 回翻分页补拉
  - `service/` — `WebSocketConnection`(长连接)、`WebSocketService`(前台服务)、`BootCompletedReceiver`
  - `notify/NotificationService.kt` — 通知渠道与优先级映射
  - `ui/` — Compose 界面、`MarkdownRenderer`、主题与格式化
- `app/src/test/kotlin/` — JUnit4 单元测试
- `scripts/` — 构建/测试/模拟器脚本，全部先 `source env.sh`

## 安全约定

- 不提交 Gotify 服务器地址、Client Token、签名密钥。
- 日志、错误信息、测试夹具不得包含真实 Token 或真实消息内容。
- 除非用户明确要求，不要 commit 或 push。

## 文档同步规则

- 架构/模块边界变化 → 更新 `docs/ARCHITECTURE.md`
- 新增或替换关键决策 → 在 `docs/DECISIONS.md` 追加 ADR，旧决策标 `Superseded` 不删除
- 完成有意义的任务 → 更新 `docs/CURRENT_STATE.md`（日期、完成项、已知问题、下一步）
- 纯格式/注释改动不要求更新 CURRENT_STATE
