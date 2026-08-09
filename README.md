# Gotify Android

[![Check](https://github.com/zuijiaosy/gotify-android/actions/workflows/check.yml/badge.svg)](https://github.com/zuijiaosy/gotify-android/actions/workflows/check.yml)
[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-brightgreen)](#构建与运行)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-purple)](app/build.gradle.kts)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

[gotify-mac](https://github.com/zuijiaosy/gotify-mac) 的安卓版：一个极简的 [Gotify](https://gotify.net) 客户端。

功能对齐 gotify-mac，而不是对齐官方 `gotify/android`——只做「收消息、看消息、通知」这三件事。

|  | 本项目 | 官方 gotify/android |
|---|---|---|
| 手写代码 | 2065 行 Kotlin | 4817 行 Kotlin |
| 资源 XML | 56 行（无 layout，界面全 Compose） | 1466 行 |
| 生成代码 | 0 | 6217 行（OpenAPI） |
| 测试 | 693 行 / 53 个用例 | 0 |
| 生产依赖 | OkHttp / kotlinx-serialization / Compose / DataStore | 另含 Retrofit、Markwon×5、Coil×2、tinylog 等 |

砍掉的功能：OIDC 登录、mTLS 与自签证书、日志查看页、系统分享推送、图片加载、
Markdown 表格与图片、消息删除、多主题、多服务器。

保留并**移植自官方**的是后台保活——那部分是 Android 平台税，砍不掉也不该重写（见 ADR-A002）。

## 界面

模拟器实测截图（Android 16 / API 36），完整流程见 [`docs/screenshots/`](docs/screenshots)。

| 消息列表 | 详情页 | 通知栏 |
|---|---|---|
| ![列表](docs/screenshots/03-message-list.png) | ![详情](docs/screenshots/04-message-detail.png) | ![通知](docs/screenshots/05-notifications.png) |

左侧色条是优先级分档（蓝 1-3 / 橙 4-7 / 红 8-10），右侧红点是未读标记。
通知栏那张能看出优先级如何映射到系统行为：优先级 8 与 4 的进提示区，
优先级 2 的和前台常驻通知一起沉到 Silent 静默区。

## 功能

- 菜单式消息列表 → 点击查看详情，Material 3 界面，跟随系统深浅色与取色
- WebSocket 实时接收，断线自动重连并补拉遗漏消息
- 系统通知，按 Gotify 优先级分四档（0 无提示 / 1-3 仅图标 / 4-7 加声音 / 8-10 加震动）
- 未读圆点与「全部已读」水位线
- Markdown 正文渲染（加粗、斜体、行内代码、链接、无序列表、标题）

## 安装

从 [Releases](https://github.com/zuijiaosy/gotify-android/releases) 下载最新的 `Gotify-Android-*.apk`
直接安装，需要 Android 8.0（API 26）或更高版本。系统会提示「来自未知来源」，按提示允许即可。

首次启动后进入设置页填写服务器地址与 Client Token（在 Gotify 网页端 CLIENTS 页创建，
注意不是 App Token）。

## 构建与运行

需要 JDK 17 + Android SDK（`minSdk 26`，`compileSdk 36`）。

```bash
scripts/build.sh      # 构建 debug APK
scripts/test.sh       # 单元测试
scripts/emulator.sh   # 启动无头模拟器
scripts/install.sh    # 安装到已连接设备
scripts/e2e.sh        # 打真实 Gotify 服务端的集成测试
```

> 请用 `scripts/` 而非直接 `./gradlew`：脚本封装了 JDK/SDK 路径与代理处理（见 ADR-A008）。

本地调试的 Gotify 服务端可以直接用 docker-compose 起一个；模拟器访问宿主机要用
`10.0.2.2:18080`，不是 `127.0.0.1`（那是模拟器自己）。

## 关于那条常驻通知

Android 8+ 要求：想让长连接在息屏后不被杀，就必须跑前台服务，而前台服务必须在通知栏
常驻一条通知。本应用把它声明为 `IMPORTANCE_MIN`，使其排在通知栏底部且永不发声。

需要说明的是，**状态栏仍会有一个常驻图标**：系统会把前台服务通知强制提升到
`IMPORTANCE_LOW`（实测 `dumpsys notification` 显示 importance=2），这是 Android 的硬性要求——
用户必须能看见有前台服务在运行，应用无法绕过。你可以在
系统设置 → 应用 → Gotify → 通知 → 连接状态 里进一步调整它的显示方式。

如果收不到消息，请检查系统是否对本应用启用了电池优化
（参考 [dontkillmyapp.com](https://dontkillmyapp.com)）。

## 发布

推送 `v` 开头的标签即触发 [`.github/workflows/release.yml`](.github/workflows/release.yml)：
跑单元测试 → 构建签名 release APK → 校验签名 → 创建 GitHub Release 并上传。
版本名取自标签，`versionCode` 取 workflow 的运行序号。

```bash
git tag v0.1.0 && git push origin v0.1.0
```

workflow 也可以在 Actions 页手动触发，只产出构建物、不创建 Release，可用来试跑。

### 配置签名密钥（首次发布前做一次）

签名密钥不进仓库，由 GitHub Secrets 注入。先在本地生成一个 keystore：

```bash
keytool -genkeypair -v -keystore release.jks -alias gotify \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -i release.jks | pbcopy   # Linux: base64 -w0 release.jks
```

再到仓库 **Settings → Secrets and variables → Actions** 添加四条：

| Secret | 值 |
|---|---|
| `KEYSTORE_BASE64` | 上一步复制的 base64 内容 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | 密钥别名（上例是 `gotify`） |
| `KEY_PASSWORD` | 密钥密码 |

**务必自行备份 `release.jks` 和密码**：Android 要求同一应用的所有版本用同一密钥签名，
密钥丢了就只能改包名重新发布，老用户无法覆盖升级。

本地也可以出签名包，把同一组值放进环境变量即可：

```bash
GOTIFY_KEYSTORE=/path/to/release.jks GOTIFY_KEYSTORE_PASSWORD=... \
GOTIFY_KEY_ALIAS=gotify GOTIFY_KEY_PASSWORD=... \
  scripts/build.sh assembleRelease
```

不设这些变量时 release 包不签名（产物是 `app-release-unsigned.apk`），日常开发用 debug 包即可。

## 文档

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — 数据流与模块边界
- [`docs/DECISIONS.md`](docs/DECISIONS.md) — 架构决策记录（ADR）
- [`docs/CURRENT_STATE.md`](docs/CURRENT_STATE.md) — 当前进度与已知限制，项目进度的唯一事实来源
- [`CLAUDE.md`](CLAUDE.md) — 面向 Coding Agent 的协作与文档同步规则

## 参与贡献

欢迎 Issue 和 PR。提交代码前请：

1. 先读上述文档，遵守既有的模块边界与代码风格。
2. 跑通 `scripts/test.sh`；行为变化请补测试。
3. 不要「优化」保活相关代码（`service/`）与通知基线逻辑，原因见 ARCHITECTURE.md 与 ADR-A002。
4. 不提交服务器地址、Token、签名密钥；测试夹具不含真实消息内容。

## License

[MIT](LICENSE) © zuijiaosy
