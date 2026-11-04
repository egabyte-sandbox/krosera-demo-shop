#!/usr/bin/env bash
# One (or N) local rounds of the demo loop, with the product's fix emulated by a hand-written commit:
#   error appears -> fix merged -> redeploy -> error gone -> "Hata üret" (git revert + redeploy) -> error is back
# Uses bug 1 in a scratch clone with a local-only controller (no GitHub, no Graylog). Run from the repo root:
#   bash scripts/loop-proof.sh [rounds]        (default 1; ~3 min per round)
set -euo pipefail

ROUNDS="${1:-1}"
SRC="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${LOOP_PROOF_DIR:-${TMPDIR:-${TEMP:-/tmp}}/demo-loop-proof}/clone"
SETTLE="${SETTLE_SECONDS:-25}"

rm -rf "$WORK"
git clone -q "$SRC" "$WORK"
cd "$WORK"
git config user.email "demo@example.test"
git config user.name "loop-proof"
git checkout -q -B main "$(git -C "$SRC" rev-parse HEAD)"
git tag -f demo-baseline > /dev/null

./mvnw -q -B -pl control -am package -DskipTests > .demo-control-build.log 2>&1 || { tail -20 .demo-control-build.log; exit 1; }
CONTROL="java -jar $WORK/control/target/demo-control.jar"
export DEMO_REPO_DIR="$WORK" DEMO_REINTRODUCE_MODE=local DEMO_BASH="$(cygpath -m "$BASH" 2>/dev/null || echo "$BASH")"

cleanup() { [ -f .demo/shop.pid ] && kill "$(cat .demo/shop.pid)" 2>/dev/null || true; }
trap cleanup EXIT

errors_since_start() { grep -c "NullPointerException" .demo/shop.log || true; }
step() { printf '\n== %s\n' "$*"; }

step "baseline deploy with scenario 1 on"
DEMO_SCENARIOS=1 bash scripts/deploy-local.sh
for _ in $(seq 1 60); do curl -s http://127.0.0.1:18450/actuator/health | grep -q UP && break; sleep 1; done
$CONTROL generate 1
sleep "$SETTLE"
BEFORE="$(errors_since_start)"
echo "bug 1 errors in log after ${SETTLE}s: $BEFORE"
[ "$BEFORE" -gt 0 ]

for round in $(seq 1 "$ROUNDS"); do
  step "round $round: fix merged (emulated product PR)"
  cat > shop/src/main/java/com/krosera/demoshop/order/AddressNormalizer.java <<EOF
package com.krosera.demoshop.order;

/** Cleans a shipping address for the label printer. */
final class AddressNormalizer {

    private AddressNormalizer() {
    }

    // fix round $round: a missing address is normalized to an empty label line
    static String normalize(String address) {
        if (address == null) {
            return "";
        }
        return address.trim().replaceAll("\\\\s+", " ").toUpperCase();
    }
}
EOF
  cat > shop/src/test/java/com/krosera/demoshop/AddressNormalizerRegressionTest.java <<'EOF'
package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.order.OrderService;
import java.util.List;
import org.junit.jupiter.api.Test;

class AddressNormalizerRegressionTest {

    @Test
    void orderWithoutAddressIsAccepted() {
        var request = new OrderRequest("ada", null, "05/11/2026", List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(new OrderService().create(request).address()).isEmpty();
    }
}
EOF
  git add -A
  git commit -q -m "fix: accept orders without an address (bug 1, round $round)"
  git rev-parse --short HEAD

  step "round $round: redeploy (scenario 1 stays on) and measure"
  DEMO_SCENARIOS=1 bash scripts/deploy-local.sh
  for _ in $(seq 1 60); do curl -s http://127.0.0.1:18450/actuator/health | grep -q UP && break; sleep 1; done
  sleep "$SETTLE"
  AFTER="$(errors_since_start)"
  echo "bug 1 errors in the redeployed shop after ${SETTLE}s: $AFTER   (traffic for scenario 1 is still flowing)"
  [ "$AFTER" -eq 0 ]
  $CONTROL status | tr ',' '\n' | grep -m1 '"inCode"' || true

  step "round $round: 'Hata üret' -> git revert + redeploy"
  $CONTROL generate 1
  sleep "$SETTLE"
  AGAIN="$(errors_since_start)"
  echo "bug 1 errors after reintroduce: $AGAIN"
  [ "$AGAIN" -gt 0 ]
  git log --oneline -3
done

step "stop shop"
cleanup
echo "LOOP-PROOF OK rounds=$ROUNDS"
