#!/usr/bin/env bash
# 构建并安装到当前连接的设备/模拟器。
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
echo "已安装。启动：adb shell am start -n com.lin.gotify/.ui.MainActivity"
