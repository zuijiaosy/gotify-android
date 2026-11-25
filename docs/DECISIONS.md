# 架构决策记录（ADR）

本项目是 [gotify-mac](../../gotify-mac) 的 Android 版。凡与 mac 版共通的决策直接继承，
本文件只记录 Android 特有的决策，编号加 `A` 前缀以示区别。

## 继承自 gotify-mac 的决策

以下决策原样沿用，不再重复论证（详见 mac 版 `docs/DECISIONS.md`）：

- **ADR-002** 远端消息以 Gotify Server 为权威来源，本地只做有限缓存
- **ADR-003** 第一版不实现跨设备已读状态同步
- **ADR-010** Markdown 正文按行拆分渲染，摘要与详情共用同一条解析路径
- **ADR-011** 本地已读状态用单一水位线（`lastReadMessageID`）

---

## ADR-A001：技术栈用原生 Kotlin + Jetpack Compose

- Status: Accepted
- Date: 2026-08-09

### Decision

用原生 Kotlin + Compose + Material 3 开发，不使用 uniapp / uni-app x 等跨端框架。

### Rationale

评估 uniapp 后否决，理由是两处硬伤：

1. **省不掉核心工作量。** 本应用的难点全在原生层——前台服务、Doze 唤醒、开机自启、通知渠道。
   uniapp 纯 JS 做不到这些，必须写原生插件再用 `uni.requireNativePlugin()` 调用，
   保活代码一行都省不掉，只是从直接写 Kotlin 变成"写 Kotlin 插件 + 套一层 JS 桥"。
   而它能帮上忙的 UI 部分（两个页面）恰恰是整个项目最简单的。
2. **工具链无法自动化。** 本项目由 AI 编写与验证，首要标准是能否命令行闭环。
   uni-app x 官方文档明确「运行和打包仍需要 HBuilderX」（GUI 工具）；
   离线打包绕开它则仍需 Android Studio + 离线 SDK，且依赖非官方的第三方打包工具。
   原生 Android 的 `./gradlew assembleDebug` / `test` / `adb` 全链路可脚本化。

Flutter / React Native 同理：为单平台应用引入跨端框架，只是多一层插件生态依赖。

### Consequences

- 只支持 Android，将来要 iOS 需另写（但 iOS 版的定位本就由 gotify-mac 覆盖）
- 换来完整的原生能力与可自动化的验证闭环

## ADR-A002：保活方案移植官方实现，不自行发明

- Status: Accepted
- Date: 2026-08-09

### Decision

WebSocket 长连接与保活逻辑整体移植自官方 `gotify/android`，包括：
`readTimeout(0)` + `pingInterval(1 分钟)`、`AlarmManager.setExact(RTC_WAKEUP)` 调度重连、
`ConnectivityManager.registerDefaultNetworkCallback` 网络恢复重连、指数退避 `5s..20min`、
`START_STICKY`、开机自启、断线重连后分页补拉、连接关闭时先验 Token 是否 401。

### Rationale

调研官方 `gotify/android` 的结论是：它臃肿的是功能，不是保活。
`WebSocketService.kt`(475 行) + `WebSocketConnection.kt`(244 行) 里几乎每一行都在应对
Android 的后台限制，这些是平台税，砍不掉。

这块代码单元测试覆盖不到，写错了要跑几天才暴露（漏消息、耗电异常），
而官方实现已被数万用户在各种 ROM 上验证多年。自行发明的收益为负。

### Consequences

- 与官方共享同一套已知行为，遇到问题可直接参考官方 issue
- 通知栏必须常驻一条前台服务通知。声明为 `IMPORTANCE_MIN` 使其沉底且不发声，
  但**系统会强制提升到 `IMPORTANCE_LOW`**（实测 importance=2），状态栏仍有常驻图标，无法绕过
- 厂商 ROM 的激进杀进程行为依然存在，需用户手动关闭电池优化

## ADR-A003：系统通知是一等公民，不沿用 mac 版 ADR-012

- Status: Accepted
- Date: 2026-08-09

### Decision

系统通知作为核心功能完整实现：按 Gotify 优先级映射到四档通知渠道
（0 无提示 / 1-3 仅图标 / 4-7 图标+声音 / 8-10 图标+声音+震动），
并处理 Android 13+ 的 `POST_NOTIFICATIONS` 运行时权限。

### Rationale

mac 版 ADR-012 放弃系统通知横幅、改用菜单栏未读圆点，原因是 **macOS 的签名限制**：
ad-hoc 签名无法获得通知授权，换 Apple Development 证书则要装 12GB Xcode、
证书年检，且系统把"拒绝"记录绑定在应用路径上无法恢复。那是平台约束下的妥协，不是产品偏好。

该约束在 Android 上完全不存在：通知只需一个运行时权限，无需任何证书。
更重要的是形态差异——手机上没有"常驻菜单栏面板"，通知栏就是用户接收消息的主入口，
放弃通知等于放弃这个应用的核心价值。

### Consequences

- 未读水位线（ADR-011）仍然保留，但角色从"唯一提醒手段"降为"应用内已读标记"
- 用户拒绝通知权限时静默降级，不崩溃也不反复弹窗

## ADR-A004：配置存 DataStore，不用可手工编辑的配置文件

- Status: Accepted
- Date: 2026-08-09

### Decision

服务器地址、Client Token 与通知偏好存入 Jetpack DataStore（应用私有目录），
通过应用内设置界面读写。不提供 mac 版那样的 `config.json`。

### Rationale

mac 版 ADR-008 把配置放在 `~/Library/Application Support/GotifyMac/config.json`，
前提是**用户可以手工编辑该文件**。Android 沙箱下应用私有目录对用户不可见（非 root 无法访问），
这个前提不成立，配置只能靠应用内界面输入，那么用 DataStore 比自己维护 JSON 文件更合适。

### Consequences

- Token 存于应用私有目录，未加密（与 mac 版 ADR-008 的安全级别一致：不引入 Keystore）
- 必须提供设置界面（mac 版可以让用户手工编辑文件应急）
- 卸载应用即清除配置

## ADR-A005：自写简易 Markdown 渲染器，不引入 Markwon

- Status: Accepted
- Date: 2026-08-09

### Decision

自行实现约 200 行的 Markdown 渲染器输出 Compose `AnnotatedString`，
支持范围对齐 mac 版 ADR-010：加粗、斜体、行内代码、链接、无序列表、ATX 标题（含可选闭合井号），
围栏代码块内一律字面量。不引入官方版使用的 Markwon（及其 CommonMark 依赖）。

### Rationale

mac 版靠系统的 `AttributedString(markdown:)` 解析行内语法，Compose 没有等价能力，
所以行内解析必须自己写——这是本项目唯一从零实现的算法。

官方版为此引入 Markwon 的 5 个模块（core、image、image-coil、ext-tables、ext-strikethrough）
外加 Coil 图片加载，而我们不支持表格与图片，用不上其中绝大部分。

### Consequences

- 行内强调采用「就近配对」的简化规则，不实现 CommonMark 完整的 left/right-flanking 判定，
  intraword 强调的边缘行为可能与 mac 版有细微差异
- 已用 mac 版 `MarkdownRenderingTests.swift` 的全部用例作为验收基准并全部通过
- 表格、图片、HTML 按字面量显示

## ADR-A006：最低支持 Android 8.0（API 26）

- Status: Accepted
- Date: 2026-08-09

### Decision

`minSdk = 26`，`targetSdk = 36`，与官方 `gotify/android` 一致。

### Rationale

API 26 是通知渠道（`NotificationChannel`）与前台服务约束的分水岭，低于此版本要维护两套通知代码路径。
Android 8.0 发布于 2017 年，覆盖率已足够高，为更老版本付出的复杂度不值得。

## ADR-A007：UI 用标准两级导航

- Status: Accepted
- Date: 2026-08-09

### Decision

消息列表页 → 点击进详情页，系统返回键回退。不模仿 mac 版的单栏↔双栏面板，
也不引入 navigation-compose，用一个 `sealed interface Screen` 状态驱动。

### Rationale

菜单栏面板形态在 Android 上不存在。手机是窄屏，两级导航是用户熟悉的交互，
代码也最简单。只有两个半页面（列表、详情、设置），引入导航库是过度设计。

### Consequences

- 平板/折叠屏不会自动变双栏布局，将来如有需要再改

## ADR-A008：Maven 仓库走阿里云镜像

- Status: Superseded by ADR-A010
- Date: 2026-08-09

### Decision

`settings.gradle.kts` 中把阿里云镜像置于官方源之前，
并在 `scripts/env.sh` 中统一清除代理环境变量。

### Rationale

开发机实测：`maven.google.com` 直连不通、经本机代理（7897 与 7890 端口）也不通，
而阿里云镜像直连 200/73ms。同时 `dl.google.com`（SDK 下载）恰好相反——直连正常但走 7897 代理失败。
若不清除代理变量，Gradle 自动下载缺失 SDK 组件时会 SSL 握手失败。

### Consequences

- 构建必须通过 `scripts/*.sh` 调用以确保环境一致，直接跑 `./gradlew` 可能因代理变量而失败
- 镜像同步存在滞后的可能，官方源作为兜底保留在列表后面

## ADR-A009：release 签名与版本号由环境变量注入，CI 打 tag 出包

- Status: Accepted
- Date: 2026-08-09

### Decision

`app/build.gradle.kts` 的 `versionName`/`versionCode` 与 release 签名配置全部读环境变量
（`GOTIFY_VERSION_NAME`、`GOTIFY_VERSION_CODE`、`GOTIFY_KEYSTORE` 及三个凭据），
未设置时用默认值且 release 包不签名。`.github/workflows/release.yml` 在推送 `v*` 标签时
从标签解析版本、从仓库 Secrets 还原 keystore、构建并发布 APK 到 Releases。

### Rationale

keystore 与密码绝不能进仓库，`signing.properties`/`local.properties` 这类本地文件又要求
每个开发者手工配置才能构建。走环境变量则默认路径零配置（不签名照样能构建、能跑测试），
只有发布路径需要凭据，与 mac 版 `APP_VERSION`/`APP_BUILD` 的做法一致。

CI 直接调 `./gradlew` 而不是 `scripts/*.sh`：后者封装的是开发机特有的 JDK/SDK 路径与代理清理
（ADR-A008），runner 上这些环境本就正确，套用反而会因硬编码路径失败。

### Consequences

- 首次发布前必须在仓库 Secrets 配置 `KEYSTORE_BASE64` 等四项，缺失时 workflow 明确失败
- keystore 一旦丢失，老用户无法覆盖升级，只能改包名重发（README「发布」一节已警告备份）
- `versionCode` 取 workflow 运行序号，单调递增但与版本名不对应；本地构建恒为 1
- CI 上的仓库列表与本地不同（见 ADR-A010）

## ADR-A010：镜像只用于 google()，且不在 CI 生效

- Status: Accepted
- Date: 2026-08-10
- Supersedes: ADR-A008

### Decision

`settings.gradle.kts` 按环境变量 `CI`（GitHub Actions 自动设置为 `true`）分两套仓库列表：

- **CI**：纯官方源，不含任何镜像。
- **开发机**：阿里云 google + public 镜像，加 `mavenCentral()` / `gradlePluginPortal()`，
  **列表中不出现 `google()`**。

`scripts/env.sh` 清除代理变量的做法不变（对 SDK 下载仍有意义）。

### Rationale

关键事实是开发机的代理是 **TUN 透明模式**：出站 TCP 被整体接管，`unset HTTP_PROXY` 之类的
环境变量对它无效——实测 Gradle daemon 在没有任何 proxy 配置（全局与项目 `gradle.properties`
都不含 proxy 项）的情况下，仍持有到 `127.0.0.1:7897` 的连接。这修正了 ADR-A008 的归因：
问题不是"代理变量没清干净"，而是本机根本没有不经代理的出口。

`maven.google.com` 会 301 重定向到 `dl.google.com`，后者的连接会被透明代理吞掉，
**而 Gradle 对此没有超时**。因此把 `google()` 留在列表末尾当兜底是有害的：
一旦某个依赖在镜像上漏命中而顺位走到它，构建不是报错而是永久挂起
（实测卡在 `:app:checkDebugAarMetadata`，日志停住无任何提示，极难判断原因）。
本地列表干脆不列 `google()`，漏命中就明确 404 报错。

阿里云 public 镜像同样保留：Maven Central 虽然直连正常（约 1s），
但删掉它之后确实出现过依赖漏命中，收益不抵风险。

GitHub runner 在境外且对 Google 源无障碍，访问阿里云是净负担，因此 CI 侧完全不用镜像。

### Consequences

- 开发机必须能访问阿里云镜像，否则无法解析 androidx/AGP 依赖，且没有兜底源
- CI 与本地走不同的仓库列表，存在「一边能解析另一边不能」的可能，需要各自跑过才算验证
- 若将来本机网络环境变化（关掉 TUN），可以重新评估是否把 `google()` 加回兜底

## ADR-A011：在官方保活方案上补握手超时、close 回应与网络切换强制重连

- Status: Accepted
- Date: 2026-11-25
- Amends: ADR-A002（保活结构不变，只补官方实现里的几个缺口）

### Decision

`WebSocketConnection`：

- 加 `callTimeout(30s)`。OkHttp 4.12 在 WebSocket 升级成功后会 `timeoutEarlyExit()`，
  所以它只约束握手，不影响 `readTimeout(0)` 的长连接。
- 重写 `onClosing`，回一个 `close(1000)`。
- 新增 `restart()`：无条件关闭并重建、清零退避。
- `close()` 对还在握手的连接用 `cancel()`，并递增代际 ID，使被关闭连接的异步回调全部作废。
- Alarm 调度抽成 `ReconnectAlarm` 接口，生产实现 `SystemReconnectAlarm` 仍是
  `AlarmManager.setExact(RTC_WAKEUP)` + Listener，行为不变，仅为单元测试可替换。

`WebSocketService`：

- 默认网络变了（`onAvailable` 收到与上次不同的 `Network`）调 `restart()`，其余情况仍调 `start()`。
- 建连流程用 `Job` + `Mutex` 串行化；重建前先把 `connection` 置空。
- 普通启动（打开应用）若连接已存在，调一次 `start()`：处于退避等待时立即重试，已连接时是空操作。
- 服务端主动关闭时同步把 Repository 状态改为「重连中」。

### Rationale

用户反馈「服务一直在跑，但经常断开且不自动重连，手动点也不一定连得上」。逐条对应：

1. **永久卡死在 CONNECTING**：`readTimeout(0)` 同样作用于握手响应读取。网络切换时 TCP
   已建立、请求已发出但响应永远不来，连接就一直停在 CONNECTING。此后网络回调和 Alarm 调的
   `start()` 都因「正在连接」而跳过，也不会排任何重连——只能杀进程。模拟器上 `docker pause`
   服务端即可复现，加超时后 30 秒内失败并进入退避。
2. **服务端关闭迟迟无感知**：OkHttp 只有双方都发过 close 才回调 `onClosed`，原实现的
   `onClosing` 是空的，服务端重启/反代断开后要等 ping 超时（1-2 分钟）才走 `onFailure`。
3. **网络切换后僵尸连接**：Wi-Fi ⇄ 移动网络切换时旧 socket 已死但状态仍是 CONNECTED，
   `start()` 直接返回，同样要等 ping 超时再加 1 分钟退避。
4. **手动重连的竞态**：`ACTION_RECONNECT` 关掉旧连接后没有置空，若这次 refresh 失败（如 401），
   已关闭的旧对象会让之后的启动一直「忽略重复启动」；连点刷新还会并发建出多条连接。
5. **退避期间打开应用无反应**：退避最长 20 分钟，期间打开应用只会看到「连接中断」。
6. **界面状态不同步**：`onClose` 分支只改了通知栏，首页一直显示「已连接」。

### Consequences

- 1、2、5 与 `close()` 作废代际均有 `WebSocketConnectionTest` 覆盖（MockWebServer），
  去掉对应修复后测试会失败，已验证
- 单元测试开启 `unitTests.isReturnDefaultValues`，因为 `android.util.Log` 在 JVM 上是桩
- 未解决：`setExact` 在 Doze 中会被推迟到维护窗口，深度休眠时断线要等亮屏/窗口才重连。
  改用 `setExactAndAllowWhileIdle` 需要 `SCHEDULE_EXACT_ALARM`（Android 14 起默认不授予）
  或改成 PendingIntent，属于更大的改动，暂不做
