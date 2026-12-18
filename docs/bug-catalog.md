# Bug catalog (REQ-DMO-001)

Eight bugs of the demo order service. Each lives in its own small class so a fix PR touches one place, and each is
switched on by a **scenario flag**: while a flag is on, the traffic generator mixes requests that hit the bug into the
normal traffic (about 6 % of ticks per active bug; bursts for 4 and 5). The bug itself is ordinary code in the
baseline, not a runtime switch: a fix PR changes the code, and the bug stays gone until the controller reverts the fix.

| # | Bug | Root-cause class | Expected product behavior | Trigger input | Logged exception | Where |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | NullPointerException on empty address | input | basic fix + PR | `POST /api/orders` with `address: null` | `java.lang.NullPointerException` | `order/AddressNormalizer` |
| 2 | Delivery date parse error (dd/MM vs MM/dd) | input | fix with an added test | `POST /api/orders`, `deliveryDate: "25/12/2026"` (day above 12) | `java.time.format.DateTimeParseException` | `order/DeliveryDateParser` |
| 3 | Pagination off-by-one, last record disappears | code logic | logic fix | `GET /api/products?page=4&size=10` (partial last page) | `catalog.ResultCountMismatchException` | `catalog/CatalogPager` |
| 4 | Wrong config key, search cache disabled | configuration | config PR instead of code | 26 parallel `GET /api/products/search?q=mug` | `catalog.CatalogStoreOverloadException` | `catalog-cache.yml` (`enable` instead of `enabled`) |
| 5 | Race in stock decrement | concurrency | deep-effort fix | 8 parallel `POST /api/stock/reserve` on `SKU-LTD` (stock 5) | `inventory.OversoldException` | `inventory/InventoryService` |
| 6 | Payment provider timeout | external service | RCA only, no PR | provider stalls 40 % of calls while flag 6 is on | `payment.PaymentProviderTimeoutException` | `payment/PaymentGatewayClient` (the stall is the provider's) |
| 7 | Birth date above 100 years rejected | business rule | decision-record flow | `POST /api/users`, birth date 104 years ago | `user.BusinessRuleViolationException` | `user/AgeRule` |
| 8 | 500 on the payment endpoint | code logic, protected flow (payment) | escalation, top of the list | `POST /api/checkout` with `installments: 0` | `java.lang.ArithmeticException` | `payment/InstallmentCalculator` |

Every record carries `service`, `version`, `commit` (full sha), `env`, `request_id` and `flow` (`login`, `order`,
`payment`, `catalog`). The `flow` field is what the product's workflow map groups problems by.

## Entry point fields (EGMS-710)

Records of a request carry `http_request_method` and `http_route` (the route template, e.g. `/api/stock/{sku}/restock`).
Records of the `payment-receipts` listener (`payment/PaymentReceiptListener`, an in-memory queue) carry
`messaging_system` and `messaging_destination_name`. The names are the OpenTelemetry ones, dots written as underscores.
The listener sends the receipt of a paid order through the provider, so while scenario 6 is on it also logs
`payment.ReceiptDeliveryException`.

## Delivery date fields (EGMS-1493)

Records of `POST /api/orders` carry `delivery_date_input`, the delivery date exactly as the form sent it (only when it
is 1-32 characters of `[0-9A-Za-z/.: -]`; anything else is left out), and, once the order is accepted,
`delivery_date`, the ISO date the order was created with. A rejected date (bug 2, day above 12) therefore still shows
its input on the error record, and an accepted day-month swap shows both values side by side: `12/05/2026` in,
`2026-12-05` out. The fields only describe what happened; the traffic generator and the parser stay as they are.

## Proof that each bug manifests

`mvnw -pl shop verify -Pcatalog` runs `BugCatalogTest`: one test per bug, each sends the trigger input to a booted
shop and asserts the HTTP status and the cataloged exception in the log. Those tests describe the baseline code, so
they are excluded from the default `verify` (a fix PR does not have to touch them).

## Logs without version (REQ-ING-006)

`SPRING_PROFILES_ACTIVE=gelf,noversion` drops `version` and `commit` from every GELF record. Docker:
`SPRING_PROFILES_ACTIVE=gelf,noversion DEPLOY_MODE=docker bash scripts/deploy-local.sh`.

## Business transaction id and sector labels (EGA-8487, book K-37, REQ-DMO-004)

`business_tx_id` is added to the request log lines (a GELF additional field like `request_id` and `flow`; no existing field changes).
It is the order number (`ORD-<n>`, flows `order` and `payment`) or the application number (`APP-<n>`, registration under flow `login`).
A client that already holds the number sends it as `X-Business-Tx-Id` (`[A-Za-z0-9_-]{1,64}`, anything else is ignored), so failed
requests carry it too; without the header the controllers derive it (order: the new order id, payment: the `orderId` of the request,
registration: the new user id). Login, catalog and stock lines have none. The traffic generator retries failed transactions
under the same number and lets some retries succeed with corrected input (bugs 1, 2, 6, 7, 8), so the Telafi count has real data:
many errors, fewer distinct transactions, some succeeded later.

`GET /demo/api/sector-labels` serves three label sets (`insurance`, `banking`, `industry`; EN + TR) for the four flow names and
the transaction-id caption (`src: shop/src/main/resources/demo/sector-labels.json`).
