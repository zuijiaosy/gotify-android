#!/usr/bin/env bash
# 所有 Gradle 调用的公共环境。用 `source scripts/env.sh` 引入。
#
# 关于代理：本机 HTTP(S)_PROXY 默认指向 127.0.0.1:7897，该端口连 dl.google.com
# 与 maven.google.com 均失败。构建所需的仓库走阿里云镜像直连最快（见 settings.gradle.kts），
# 因此这里统一清掉代理变量，否则 Gradle 自动下载 SDK 组件时会 SSL 握手失败。

export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"

unset HTTP_PROXY HTTPS_PROXY ALL_PROXY http_proxy https_proxy all_proxy
