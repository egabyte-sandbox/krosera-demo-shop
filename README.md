# krosera-demo-shop

Demo customer application for Krosera (Paperclip project KRS, issue EGA-8172, book 03d REQ-DMO-001/002). Public sandbox copy (K-36), deleted after the 1b acceptance.
It plays an ordinary customer app: the product opens fix PRs against this repo and never sees product code here.
Synthetic data only. GitHub Actions is off for all Egabyte repos: build and redeploy are local scripts.

| Part | What it is |
| --- | --- |
| `shop/` | Spring Boot 4.0.8 order service (catalog, orders, stock, checkout, users), 8 cataloged bugs, traffic generator, GELF logging to Graylog. Port **18450**. |
| `control/` | Plain-JDK demo controller and scenario panel ("Hata üret", "Durdur", "Sıfırla"). Port **18451**, loopback only. |
| `scripts/deploy-local.sh` | The "CD": build, then (re)start the shop as a host process or a container. Writes `.demo/last-build.txt`. |
| `scripts/loop-proof.sh` | One or more full loop rounds in a scratch clone. |
| `docs/bug-catalog.md` | The eight bugs: class, trigger, expected exception, file. |

## Run

```bash
./mvnw -B verify                              # shop + control, unit tests (about 1 min)
bash scripts/deploy-local.sh                  # host process on 127.0.0.1:18450, traffic on, GELF off
DEPLOY_MODE=docker DEMO_SCENARIOS=1,3 bash scripts/deploy-local.sh   # container on the Krosera Graylog network
java -jar control/target/demo-control.jar     # scenario panel on http://127.0.0.1:18451/
```

Settings are environment variables. Shop: `DEMO_SCENARIOS` (active bugs at start, `1,4`), `DEMO_TRAFFIC` (`false` turns
the generator off), `DEMO_ENV`, `DEMO_COMMIT` (set by the deploy script to the full sha), profile `gelf` (log to
`GELF_HOST:GELF_PORT`, TCP, null-byte framed; default `graylog:12201`), profile `noversion` (records without
version/commit, REQ-ING-006). Controller: `DEMO_REPO_DIR`, `DEMO_BASE_TAG` (`demo-baseline`), `DEMO_BRANCH` (`main`),
`DEMO_SHOP_URL`, `DEMO_CONTROL_PORT`, `DEMO_BASH` (Git Bash path on Windows), `DEMO_REINTRODUCE_MODE` (`pr` default, `local`).

## The loop (REQ-DMO-002)

1. **Hata üret** (panel or `java -jar demo-control.jar generate <n>`): if bug *n* is in the code, only its traffic is
   switched on. If a merged fix removed it, the controller reverts that fix (a `git revert` PR, squash-merged; in `local`
   mode a plain commit), redeploys with `deploy-local.sh`, waits for health, then switches the traffic on.
2. The generator sends the trigger input; the same stack trace lands in Graylog.
3. The product catches it (new problem, or regression after a deployed fix), opens a fix PR; the presenter merges it.
4. Redeploy (`scripts/deploy-local.sh`): the error disappears from Graylog while the bug traffic keeps flowing.
5. Back to 1. The number of rounds is not limited; Graylog is never cleared.

**Sıfırla** closes open PRs whose branch starts with `krosera/` (`DEMO_AUTOFIX_PREFIX`), restores the tree of the
`demo-baseline` tag with one commit (history is kept, no force-push) and redeploys without scenarios.

`demo-baseline` is a tag on the `main` commit that holds all eight bugs; the Release engineer creates it after the
first merge of this code. Pull-request mode needs `gh` logged in with push and merge rights on this repo.

## Acceptance test hooks (EGMS-1954)

Test-environment knobs for the Krosera phase 1 acceptance run; the eight bugs, their traffic and the 8x30 criterion are
unchanged.

- `DEMO_VERSION` overrides the logged `version` (default: the build version); `DEMO_TRAFFIC_RATE` (requests/s, decimal,
  `0` = no generated traffic) and `DEMO_TRAFFIC_BASE_URL` (send the generated traffic through a load balancer) let two
  instances share one traffic stream.
- **GELF gate** (profile `gelf`): `GET /demo/api/gelf` (state `open|cut|flushing`, mode, `buffered`, `dropped`,
  `overflow`, `flushed`), `PUT /demo/api/gelf/cut?mode=loss` (records of the cut never reach Graylog),
  `PUT /demo/api/gelf/cut?mode=buffer` (records are held, `GELF_BUFFER_LIMIT` default 200000), `PUT /demo/api/gelf/open`
  (held records are sent first, in order, with their own timestamps). The shop keeps serving throughout.
- **Refunds:** `POST /api/orders/{id}/refund` `{"refundId":"RF-...","type":"partial|full","amount":"120.50","installments":3}`.
  Records carry `refund_id`, `refund_type`; the single completion record adds `refund_status=completed`. A retry with
  the same `refundId` after completion answers `replayed` without a second completion. Demo-only header
  `X-Demo-Refund-Outcome: fail` (provider declines, 502) or `stall` (202 pending, no completion record).
  Error path: a partial refund whose amount does not split evenly over the installments (e.g. 100.00 over 3) fails
  with `ArithmeticException` (`RefundSplitter`). Refund traffic is off by default: `DEMO_REFUND_TRAFFIC=true` or
  `PUT /demo/api/refund-scenario?active=true`.

## Structured records in tests (EGMS-3195)

The tests that boot the shop run with the `test` profile: every log record is also printed to the console as one JSON
line, with the same encoder and fields (`RecordEncoder`) as the shipped one. Krosera's evidence guard counts these lines
in the test output of a pull request, so a renamed transaction id, a dropped version field or a dropped completion field
is seen before the merge.

## Reconciliation demo (EGMS-1502)

A separate, fixed-data demo call in the controller (`control/`, package `recon`); the eight bugs, the random traffic
and the phase 1 criterion are unchanged. In memory, per run (the last 50 runs), no new process, database or queue; no
payment, refund, legal invoice or notification is created.

- `POST /demo/runs?scenario=standard|clean|price-d` (controller port, default `standard`): for each of four business
  transactions A-D (`X-Business-Tx-Id: ORD-<run>-<letter>`, retries keep it) the driver writes the approval
  (product, approved quantity, unit price 100 TL), then sends a real `POST /api/orders` to `DEMO_SHOP_URL` (delivery
  date `06/06/2026`) and hands the product and quantity read from the HTTP 201 body to the sample invoice desk, which
  prices them with its own tariff. The driver makes the deviations: in `standard` A is approved for 3 and ordered as 2,
  B gets no invoice, C two different invoices, D one invoice sent twice; `clean` is the healthy run; `price-d` is
  `standard` with D invoiced at 90 TL. The invoice desk is never given the approvals.
- Exports, read-only: `GET /demo/runs/{runId}` (price list, `invoiceDueSeconds`, transactions),
  `/approvals`, `/orders` (fields from the order responses; both listed only once the run has finished, with
  `complete: true` and `completeThrough`; while it runs 409 `status: running`, `records: null`), `/invoices` (every delivery as delivered: tx id, invoice
  id, product, quantity, amount in kuruş, currency). `/invoices` states `status` (`collecting` = complete up to the last
  processed delivery, `complete` = the driver sealed the run, complete up to the read) and `completeThrough`. A run the
  process does not hold (lost with a restart, evicted) answers 404 `status: unknown`, `records: null`, never an empty
  complete list. The scenario name is only in the start answer and `GET /demo/runs`; no export carries an expected
  finding. `DEMO_INVOICE_DUE_SECONDS` (default 300) sets the due time published in the run metadata.
- The expected findings and the reference evaluator are test code only (`ReconDemoTest`, `ReferenceEvaluator`).

## Build time (REQ-DMO-002 target: under 90 s)

Measured on the Egabyte build PC, `mvnw -pl shop clean package` including unit tests: 36, 43 and 41 s; without tests
11 s. Docker image with warm cache: 9 s. See `.demo/last-build.txt` after each deploy.
