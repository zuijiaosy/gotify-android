# 架构

## 数据流

```
                    ┌─────────────────────────────┐
                    │   Gotify Server (REST + WS) │
                    └──────────┬──────────────────┘
                               │
              ┌────────────────┴─────────────────┐
              │                                  │
     GotifyClient (REST)              WebSocketConnection (长连接)
              │                                  │
              └────────────┬─────────────────────┘
                           │  由 WebSocketService（前台服务）驱动
                           ▼
                  ┌──────────────────┐
                  │ GotifyRepository │  ← Application 级单例，唯一数据源
                  │  · MessageStore  │     所有状态变更在 Mutex 内串行
                  │  · 连接状态       │
                  │  · 通知基线       │
                  └────────┬─────────┘
                           │ StateFlow<UiState>
                           ▼
                  MainActivity → Compose UI
                           │
                  NotificationService（系统通知）
```

## 为什么 Repository 必须是 Application 级

mac 版的 `AppModel` 同时持有 WebSocket 流与 UI 状态，因为 macOS 上进程常驻、视图不会被系统销毁。

Android 不同：Activity 会随转屏、退到后台、内存回收而销毁重建。若把连接和消息放在 Activity 或
其 ViewModel 里，每次重建都会断线重连并丢失已加载的消息。因此：

- **连接**活在 `WebSocketService`（前台服务）——只有前台服务能在息屏后继续跑
- **状态**活在 `GotifyRepository`（Application 单例）——Activity 重建后重新观察即可
- **UI** 只读 `StateFlow`，不直接发请求、不直接碰 Token

## 模块边界（改动时保持）

| 模块 | 文件 | 职责 | 禁止 |
|---|---|---|---|
| 配置 | `data/AppSettings.kt` | DataStore 读写，容错解码 | 不发网络请求 |
| 模型 | `model/GotifyModels.kt` | JSON 结构与派生属性 | 不做 IO |
| REST | `net/GotifyClient.kt` | 拉取用户/应用/消息、回翻分页补拉 | 不碰 UI、不写状态 |
| 长连接 | `service/WebSocketConnection.kt` | WebSocket 生命周期、重连退避、Alarm 唤醒 | 不解释业务语义 |
| 服务 | `service/WebSocketService.kt` | 前台服务、网络回调、把流事件转发给 Repository | 不直接改 UI |
| 仓库 | `data/GotifyRepository.kt` | 合并/去重/排序、连接状态、通知基线 | 不认识 Compose |
| 纯逻辑 | `data/MessageStore.kt` | 去重、降序、200 条上限 | 无网络无 UI，必须可单测 |
| 渲染 | `ui/MarkdownRenderer.kt` | Markdown → AnnotatedString、纯文本摘要 | 无状态，必须可单测 |
| 通知 | `notify/NotificationService.kt` | 渠道创建、优先级映射、权限检查 | 不决定"要不要通知" |
| 界面 | `ui/*Screen.kt` | 展示与交互 | 不发请求、不读 Token |

「要不要通知」的判断集中在 `GotifyRepository.notifyIfEnabled`，这是唯一出口。

## 两处必须保留的精妙设计

这两处都移植自 mac 版 `AppModel.swift`，解决的是真实发生过的漏通知/重复通知问题，
改动时务必理解清楚再动：

### 1. 通知基线（notifyBaseline + pendingStreamNotifyIDs）

重连后要补拉断线期间的消息，但补拉回来的消息里既有"断线期间新到的"（该通知），
也有"本来就看过的"（不该通知）。基线机制：

- 初始加载成功后，记下当时的最大 id 作为基线（空历史时为 0）
- 补拉回来 id **大于基线**的都是新消息，补发通知
- 若初始加载失败，基线未知，此时补拉内容新旧莫辨 → 不直接通知，
  而是记入 `pendingStreamNotifyIDs`；其中随后又收到 WebSocket 缓冲事件的
  （证明确实是刚到的新消息）由 `onStreamMessage` 补发通知，恰好一次

### 2. 连接代际校验

`WebSocketConnection` 用自增 ID 标记每一代连接，回调经 `syncExec(id)` 检查后才执行，
旧连接的回调静默丢弃。否则重连过程中旧连接的延迟回调会串写状态。
mac 版用 `refreshGeneration` 做同一件事。主动 `close()` 也会推进代际，
否则被丢弃的连接对象会因 `cancel()` 引发的异步 `onFailure` 自己排一个重连 Alarm。

重连入口（均见 ADR-A011）：失败后的指数退避 Alarm、服务端关闭后 15 秒、
默认网络切换时强制 `restart()`、打开应用时 `start()`（退避中立即重试）、手动刷新（整条重建）。
握手有 30 秒 `callTimeout`，保证不会永久停在 CONNECTING。

`GotifyRepository` 则用 `Mutex` 串行化所有状态变更，保证流事件与手动刷新不会交错。

## 与官方 gotify/android 的关系

保活部分（`WebSocketConnection` / `WebSocketService` 的结构、重连策略、Alarm 调度）
移植自官方实现，见 ADR-A002；在其基础上补了握手超时、close 回应、
网络切换强制重连等缺口，见 ADR-A011。其余部分独立实现，砍掉了官方的 OIDC 登录、mTLS、
日志页、分享推送、图片加载、Markdown 表格与图片、消息删除、多主题等功能。

规模对比：官方约 12500 行（Kotlin 4817 + 资源 XML 1466 + OpenAPI 生成的 Java 6217，零测试），
本项目 2065 行 Kotlin + 56 行资源 XML（无 layout 文件，界面全 Compose）+ 693 行测试。
