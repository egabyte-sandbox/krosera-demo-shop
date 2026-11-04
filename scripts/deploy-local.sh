#!/usr/bin/env bash
# Local redeploy of the demo shop (the "CD" of this repo; GitHub Actions is off for all Egabyte repos).
# Builds the current checkout and replaces the running shop. Records the build time in .demo/last-build.txt.
#
#   DEPLOY_MODE=process (default)  run the jar on the host (loopback 18450), pid in .demo/shop.pid
#   DEPLOY_MODE=docker             build the layered image, recreate the container on the Graylog network
#
# Env passed through to the shop: DEMO_SCENARIOS (e.g. "1,4"), DEMO_ENV, SPRING_PROFILES_ACTIVE (docker: gelf).
set -euo pipefail
cd "$(dirname "$0")/.."

MODE="${DEPLOY_MODE:-process}"
COMMIT="$(git rev-parse --short=7 HEAD)"
# The commit field carries the full sha: a short one such as 849e691 is parsed as a number by Graylog.
FULL_COMMIT="$(git rev-parse HEAD)"
STATE_DIR=".demo"
mkdir -p "$STATE_DIR"

# Windows keeps the running jar locked, so the old process goes down before the build rewrites it.
if [ "$MODE" = "process" ] && [ -f "$STATE_DIR/shop.pid" ]; then
  kill "$(cat "$STATE_DIR/shop.pid")" 2>/dev/null || true
  rm -f "$STATE_DIR/shop.pid"
  sleep 2
fi

started=$(date +%s)
./mvnw -q -B -pl shop package > "$STATE_DIR/build.log" 2>&1 || { tail -30 "$STATE_DIR/build.log"; exit 1; }
built=$(date +%s)

case "$MODE" in
  process)
    DEMO_COMMIT="$FULL_COMMIT" DEMO_SCENARIOS="${DEMO_SCENARIOS:-}" \
      nohup java -Xmx256m -XX:-OmitStackTraceInFastThrow -jar shop/target/krosera-demo-shop.jar > "$STATE_DIR/shop.log" 2>&1 < /dev/null &
    echo $! > "$STATE_DIR/shop.pid"
    ;;
  docker)
    docker build -q -t "ega-test-krs-demo-shop:$COMMIT" --build-arg "REVISION=$COMMIT" -f Dockerfile . > /dev/null
    DEMO_IMAGE="ega-test-krs-demo-shop:$COMMIT" DEMO_COMMIT="$FULL_COMMIT" DEMO_SCENARIOS="${DEMO_SCENARIOS:-}" \
      docker compose -p ega-test-krs-demo -f compose.yaml up -d --no-deps --force-recreate shop > /dev/null
    ;;
  *)
    echo "unknown DEPLOY_MODE=$MODE" >&2
    exit 2
    ;;
esac
finished=$(date +%s)

printf 'commit=%s mode=%s build_seconds=%d deploy_seconds=%d\n' "$COMMIT" "$MODE" \
  "$((built - started))" "$((finished - built))" | tee "$STATE_DIR/last-build.txt"
