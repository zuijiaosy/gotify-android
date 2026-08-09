#!/usr/bin/env bash
# 跑 JVM 单元测试（不需要设备）。
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
./gradlew testDebugUnitTest "$@"
