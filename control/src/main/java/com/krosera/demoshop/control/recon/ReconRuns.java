package com.krosera.demoshop.control.recon;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reconciliation demo (EGMS-1502): the driver and its run registry. One run, in this order per transaction:
 * <ol>
 *   <li>write the approval (business transaction, product, approved quantity, unit price) to the run's ledger;</li>
 *   <li>prepare and send a real {@code POST /api/orders} with {@code X-Business-Tx-Id: ORD-<run>-<letter>}
 *   (retries keep the id); the scenario may change the quantity at this point;</li>
 *   <li>hand the order receipt (product and quantity read from the HTTP 201 body) to the invoice desk.</li>
 * </ol>
 * Approvals, order receipts and invoices are exported separately. Approvals and order receipts are listed only once
 * the run has finished ({@code complete: true}, {@code completeThrough} = end of the run); while it runs, or for a run
 * not held here, the answer is 409 or 404 with {@code complete: false} and {@code records: null}. The scenario name is shown only to the operator
 * (start answer, run list), never in the exports. In memory only, per process; at most {@link InvoiceDesk#MAX_RUNS}
 * runs are kept. No payment, refund, legal invoice or notification is created.
 */
public final class ReconRuns {

    static final String ADDRESS = "12 Market Street, Springfield";
    static final String DELIVERY_DATE = "06/06/2026";
    static final String CUSTOMER = "recon-demo";
    static final int MAX_ATTEMPTS = 3;
    private static final Pattern RUN_PATH = Pattern.compile("^/demo/runs/([A-Za-z0-9-]{1,40})(?:/(approvals|orders|invoices))?$");

    private final ShopOrders shop;
    private final Clock clock;
    private final Duration invoiceDue;
    private final InvoiceDesk desk;
    private final Map<String, Run> runs = new LinkedHashMap<>();
    private final Object driverLock = new Object();
    private long lastRunMillis;

    public ReconRuns(ShopOrders shop, Clock clock, Duration invoiceDue) {
        this(shop, clock, invoiceDue, new InvoiceDesk(clock));
    }

    ReconRuns(ShopOrders shop, Clock clock, Duration invoiceDue, InvoiceDesk desk) {
        this.shop = shop;
        this.clock = clock;
        this.invoiceDue = invoiceDue;
        this.desk = desk;
    }

    /** HTTP status and JSON body for a {@code /demo/runs} request, or empty if the path is not ours. */
    public Optional<Reply> handle(String method, String path, String query) {
        if (!path.equals("/demo/runs") && !path.startsWith("/demo/runs/")) {
            return Optional.empty();
        }
        try {
            if (path.equals("/demo/runs")) {
                if (method.equals("POST")) {
                    return Optional.of(new Reply(201, Json.write(start(Scenario.of(param(query, "scenario", "standard"))))));
                }
                if (method.equals("GET")) {
                    return Optional.of(new Reply(200, Json.write(list())));
                }
                return Optional.of(new Reply(405, Json.write(Map.of("message", "use GET or POST"))));
            }
            Matcher matcher = RUN_PATH.matcher(path);
            if (!method.equals("GET") || !matcher.matches()) {
                return Optional.of(new Reply(404, Json.write(Map.of("message", "not found"))));
            }
            String runId = matcher.group(1);
            String part = matcher.group(2) == null ? "" : matcher.group(2);
            if (part.equals("invoices")) {
                return Optional.of(desk.read(runId).map(feed -> new Reply(200, Json.write(feed)))
                        .orElseGet(() -> new Reply(404, Json.write(desk.unknown(runId)))));
            }
            Run run = run(runId);
            if (run == null) {
                return Optional.of(new Reply(404, Json.write(incomplete(runId, "unknown",
                        "this controller does not hold the run (never started here, evicted, or lost with a restart)"))));
            }
            if (part.isEmpty()) {
                return Optional.of(new Reply(200, Json.write(run.meta())));
            }
            // Status and finish time in one read (EGMS-2061): once it says finished, the records can no longer change.
            Run.State state = run.state();
            if (state.finishedAt() == null) {
                return Optional.of(new Reply(409, Json.write(incomplete(runId, state.status(),
                        "the run is still running; its " + part + " are listed once it has finished"))));
            }
            List<Map<String, Object>> rows = part.equals("approvals")
                    ? run.ledger.all().stream().map(Approval::toJson).toList()
                    : run.receipts().stream().map(OrderReceipt::toJson).toList();
            return Optional.of(new Reply(200, Json.write(records(runId, state.status(), state.finishedAt(), rows))));
        } catch (IllegalArgumentException e) {
            return Optional.of(new Reply(400, Json.write(Map.of("message", String.valueOf(e.getMessage())))));
        }
    }

    /** Runs the four transactions of the scenario against the shop and returns the run's metadata. */
    Map<String, Object> start(Scenario scenario) {
        synchronized (driverLock) {
            String runId = newRunId();
            Run run = new Run(runId, scenario, clock.instant());
            Map<String, Long> tariff = new LinkedHashMap<>();
            for (Scenario.Tx tx : Scenario.TRANSACTIONS) {
                tariff.put(tx.sku(), scenario.invoicePrice(tx));
            }
            desk.open(runId, tariff, Scenario.CURRENCY);
            register(run);
            for (Scenario.Tx tx : Scenario.TRANSACTIONS) {
                String txId = "ORD-" + runId + "-" + tx.letter();
                run.ledger.record(new Approval(txId, tx.sku(), tx.approvedQty(), Scenario.UNIT_PRICE_KURUS,
                        Scenario.CURRENCY, clock.instant()));
                OrderReceipt receipt = order(txId, tx.sku(), scenario.orderedQty(tx));
                run.add(receipt);
                if (!receipt.created()) {
                    continue;
                }
                for (int i = 0; i < scenario.invoices(tx); i++) {
                    String invoiceId = desk.issue(runId, receipt);
                    if (scenario.redeliver(tx)) {
                        desk.redeliver(runId, invoiceId);
                    }
                }
            }
            desk.seal(runId);
            run.finish(clock.instant());
            Map<String, Object> answer = new LinkedHashMap<>(run.meta());
            answer.put("scenario", scenario.id);
            return answer;
        }
    }

    private OrderReceipt order(String txId, String sku, int qty) {
        String body = Json.write(Map.of("customer", CUSTOMER, "address", ADDRESS, "deliveryDate", DELIVERY_DATE,
                "items", List.of(itemJson(sku, qty))));
        int attempts = 0;
        String error = null;
        int status = 0;
        while (attempts < MAX_ATTEMPTS) {
            attempts++;
            try {
                ShopOrders.Response response = shop.post(txId, body);
                status = response.status();
                if (status == 201) {
                    return fromCreated(txId, sku, attempts, response.body());
                }
                error = "HTTP " + status;
                if (status < 500) {
                    break;
                }
            } catch (IOException e) {
                error = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        }
        return new OrderReceipt(txId, status, attempts, null, null, null, null, clock.instant(), error);
    }

    private OrderReceipt fromCreated(String txId, String sku, int attempts, String body) {
        try {
            Map<String, Object> order = Json.object(Json.parse(body));
            for (Object item : Json.array(order.get("items"))) {
                Map<String, Object> line = Json.object(item);
                if (sku.equals(line.get("sku"))) {
                    return new OrderReceipt(txId, 201, attempts, ((Number) order.get("id")).longValue(), sku,
                            ((Number) line.get("qty")).intValue(), (String) order.get("deliveryDate"), clock.instant(), null);
                }
            }
            return new OrderReceipt(txId, 201, attempts, null, null, null, null, clock.instant(),
                    "201 without an item for " + sku);
        } catch (RuntimeException e) {
            return new OrderReceipt(txId, 201, attempts, null, null, null, null, clock.instant(),
                    "unreadable 201 body: " + e.getMessage());
        }
    }

    private static Map<String, Object> itemJson(String sku, int qty) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("sku", sku);
        item.put("qty", qty);
        return item;
    }

    private String newRunId() {
        long millis = Math.max(clock.millis(), lastRunMillis + 1);
        lastRunMillis = millis;
        return "R" + Long.toString(millis, 36).toUpperCase(Locale.ROOT);
    }

    private synchronized void register(Run run) {
        runs.put(run.runId, run);
        while (runs.size() > InvoiceDesk.MAX_RUNS) {
            runs.remove(runs.keySet().iterator().next());
        }
    }

    private synchronized Run run(String runId) {
        return runs.get(runId);
    }

    private synchronized List<Object> list() {
        List<Object> rows = new ArrayList<>();
        for (Run run : runs.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("runId", run.runId);
            row.put("scenario", run.scenario.id);
            row.put("startedAt", run.startedAt.toString());
            row.put("status", run.status());
            rows.add(row);
        }
        return rows;
    }

    /** A finished run's approvals or order receipts: complete, nothing is added after {@code finishedAt}. */
    private static Map<String, Object> records(String runId, String status, Instant finishedAt,
            List<Map<String, Object>> rows) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("runId", runId);
        json.put("status", status);
        json.put("complete", true);
        json.put("completeThrough", finishedAt.toString());
        json.put("records", rows);
        return json;
    }

    /** No list at all (never an empty or partial one) while the run is running or when it is not held here. */
    private static Map<String, Object> incomplete(String runId, String status, String message) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("runId", runId);
        json.put("status", status);
        json.put("complete", false);
        json.put("completeThrough", null);
        json.put("records", null);
        json.put("message", message);
        return json;
    }

    private static String param(String query, String name, String fallback) {
        if (query != null) {
            for (String pair : query.split("&")) {
                if (pair.startsWith(name + "=")) {
                    return pair.substring(name.length() + 1);
                }
            }
        }
        return fallback;
    }

    public record Reply(int status, String body) {
    }

    private final class Run {
        final String runId;
        final Scenario scenario;
        final Instant startedAt;
        final ApprovalLedger ledger = new ApprovalLedger();
        private final List<OrderReceipt> receipts = new ArrayList<>();
        private Instant finishedAt;

        Run(String runId, Scenario scenario, Instant startedAt) {
            this.runId = runId;
            this.scenario = scenario;
            this.startedAt = startedAt;
        }

        synchronized void add(OrderReceipt receipt) {
            receipts.add(receipt);
        }

        synchronized List<OrderReceipt> receipts() {
            return List.copyOf(receipts);
        }

        synchronized void finish(Instant at) {
            finishedAt = at;
        }

        /** Status and finish time read together, so a run finishing in between cannot mix the two. */
        synchronized State state() {
            return new State(status(), finishedAt);
        }

        synchronized String status() {
            if (finishedAt == null) {
                return "running";
            }
            return receipts.stream().allMatch(OrderReceipt::created) ? "done" : "failed";
        }

        synchronized Map<String, Object> meta() {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("runId", runId);
            json.put("status", status());
            json.put("startedAt", startedAt.toString());
            json.put("finishedAt", finishedAt == null ? null : finishedAt.toString());
            json.put("currency", Scenario.CURRENCY);
            Map<String, Object> prices = new LinkedHashMap<>();
            for (Scenario.Tx tx : Scenario.TRANSACTIONS) {
                prices.put(tx.sku(), Scenario.UNIT_PRICE_KURUS);
            }
            json.put("priceListKurus", prices);
            json.put("invoiceDueSeconds", invoiceDue.toSeconds());
            json.put("transactions", Scenario.TRANSACTIONS.stream().map(tx -> "ORD-" + runId + "-" + tx.letter()).toList());
            json.put("exports", List.of("/demo/runs/" + runId + "/approvals", "/demo/runs/" + runId + "/orders",
                    "/demo/runs/" + runId + "/invoices"));
            return json;
        }

        record State(String status, Instant finishedAt) {
        }
    }
}
