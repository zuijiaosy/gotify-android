#!/usr/bin/env bash
# 打真实 Gotify 服务端的集成测试。
#
# 会自动在本地服务端创建临时 client/application token（不写入仓库），
# 也可以用环境变量指定已有的：
#   GOTIFY_URL / GOTIFY_CLIENT_TOKEN / GOTIFY_APP_TOKEN
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

export GOTIFY_URL="${GOTIFY_URL:-http://127.0.0.1:18080}"
ADMIN="${GOTIFY_ADMIN:-admin:admin}"

if ! curl -s -o /dev/null --noproxy '*' --max-time 5 "$GOTIFY_URL/health"; then
    echo "✗ Gotify 服务端不可达：$GOTIFY_URL"
    echo "  启动：docker compose -f ../gotify-mac/deploy/gotify/docker-compose.yml up -d"
    exit 1
fi

mint() { # $1=endpoint $2=name
    curl -s --noproxy '*' -u "$ADMIN" -X POST "$GOTIFY_URL/$1" \
        -H "Content-Type: application/json" -d "{\"name\":\"$2\"}" |
        python3 -c "import sys,json;print(json.load(sys.stdin)['token'])"
}

export GOTIFY_CLIENT_TOKEN="${GOTIFY_CLIENT_TOKEN:-$(mint client e2e-client)}"
export GOTIFY_APP_TOKEN="${GOTIFY_APP_TOKEN:-$(mint application e2e-app)}"
export GOTIFY_E2E=1

echo "服务端 ${GOTIFY_URL} ，token 已就绪（不打印）"
./gradlew testDebugUnitTest --tests '*IntegrationTest*' --rerun-tasks "$@"
