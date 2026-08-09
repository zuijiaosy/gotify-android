#!/usr/bin/env bash
# 构建 debug APK。产物：app/build/outputs/apk/debug/app-debug.apk
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
./gradlew assembleDebug "$@"
echo
ls -lh app/build/outputs/apk/debug/app-debug.apk
