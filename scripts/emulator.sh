#!/usr/bin/env bash
# 启动无头模拟器并等待开机完成。
# 无头（-no-window）是有意选择：不依赖图形界面权限，验证界面用 `adb exec-out screencap` 截图。
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

AVD="${AVD_NAME:-gotify_test}"

if adb devices | grep -q emulator; then
    echo "模拟器已在运行"
else
    echo "启动模拟器 $AVD …"
    nohup emulator -avd "$AVD" -no-window -no-audio -no-boot-anim \
        -gpu swiftshader_indirect > /tmp/emulator.log 2>&1 &
    adb wait-for-device
fi

echo -n "等待开机完成"
for _ in $(seq 1 120); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
        echo " ✓"
        adb shell input keyevent 82 >/dev/null 2>&1 || true  # 解锁屏幕
        exit 0
    fi
    echo -n "."
    sleep 2
done

echo " ✗ 超时，见 /tmp/emulator.log"
exit 1
