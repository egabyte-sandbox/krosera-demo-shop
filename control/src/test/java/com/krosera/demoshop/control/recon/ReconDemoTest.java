package com.krosera.demoshop.control.recon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.krosera.demoshop.control.recon.ReferenceEvaluator.Kind;
import com.krosera.demoshop.control.recon.ReferenceEvaluator.Result;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * EGMS-1502 acceptance criteria 1-5 of the reconciliation demo, run against a shop that answers like the real one and
 * judged by the test-only {@link ReferenceEvaluator}. Criterion 6 (BugCatalogTest and the default verify unchanged)
 * is the shop module's own suite.
 */
class ReconDemoTest {

    private static final Duration DUE = Duration.ofSeconds(300);

    private FakeShop shop;
    private MutableClock clock;
    private ReconRuns recon;

    @BeforeEach
    void start() throws IOException {
        shop = new FakeShop();
        clock = new MutableClock(Instant.parse("2026-12-18T09:00:00Z"));
        recon = new ReconRuns(ShopOrders.http(shop.url()), clock, DUE);
    }

    @AfterEach
    void stop() {
        shop.close();
    }

    @Test
    void standardRunSendsFourRealOrdersWithTheDeviationMadeByTheDriver() {
        String runId = startRun("standard");

        assertThat(shop.received()).extracting(FakeShop.Received::txId)
                .containsExactly("ORD-" + runId + "-A", "ORD-" + runId + "-B", "ORD-" + runId + "-C", "ORD-" + runId + "-D");
        Map<String, Object> sentA = Json.object(Json.parse(shop.received().get(0).body()));
        assertThat(sentA.get("deliveryDate")).isEqualTo("06/06/2026");
        assertThat(Json.object(Json.array(sentA.get("items")).get(0)).get("qty")).isEqualTo(2L);

        List<Map<String, Object>> approvals = records(get(runId, "/approvals"));
        assertThat(approvals).extracting(a -> a.get("qty")).containsExactly(3L, 1L, 1L, 1L);
        assertThat(approvals).extracting(a -> a.get("unitPriceKurus")).containsOnly(10_000L);

        List<Map<String, Object>> orders = records(get(runId, "/orders"));
        assertThat(orders).extracting(o -> o.get("httpStatus")).containsOnly(201L);
        assertThat(orders).extracting(o -> o.get("qty")).containsExactly(2L, 1L, 1L, 1L);
        assertThat(orders).extracting(o -> o.get("deliveryDate")).containsOnly("2026-06-06");

        Map<String, Object> invoices = get(runId, "/invoices");
        assertThat(invoices.get("status")).isEqualTo("complete");
        assertThat(records(invoices)).extracting(r -> r.get("txId") + ":" + r.get("invoiceId") + ":" + r.get("qty") + ":" + r.get("amountKurus"))
                .containsExactly(
                        "ORD-" + runId + "-A:INV-" + runId + "-1:2:20000",
                        "ORD-" + runId + "-C:INV-" + runId + "-2:1:10000",
                        "ORD-" + runId + "-C:INV-" + runId + "-3:1:10000",
                        "ORD-" + runId + "-D:INV-" + runId + "-4:1:10000",
                        "ORD-" + runId + "-D:INV-" + runId + "-4:1:10000");
        assertThat(records(invoices)).allSatisfy(r -> assertThat(r.get("currency")).isEqualTo("TRY"));
    }

    @Test
    void theApprovalIsWrittenBeforeTheOrderRequestAndRetriesKeepTheTransactionId() {
        Map<String, Instant> firstArrival = new LinkedHashMap<>();
        shop.onRequest = txId -> firstArrival.putIfAbsent(txId, clock.instant());
        shop.failOnce.add("-A");

        String runId = startRun("standard");

        List<Map<String, Object>> approvals = records(get(runId, "/approvals"));
        assertThat(firstArrival).hasSize(4);
        for (Map<String, Object> approval : approvals) {
            assertThat(Instant.parse((String) approval.get("approvedAt")))
                    .isBefore(firstArrival.get((String) approval.get("txId")));
        }
        assertThat(shop.received()).extracting(FakeShop.Received::txId).startsWith("ORD-" + runId + "-A", "ORD-" + runId + "-A");
        assertThat(records(get(runId, "/orders")).get(0).get("attempts")).isEqualTo(2L);
    }

    /** Review finding (K1 round 1): no empty or partial approval/order list while the run is still running. */
    @Test
    void approvalsAndOrdersAreNotListedWhileTheRunIsRunning() {
        List<ReconRuns.Reply> duringRun = new ArrayList<>();
        shop.onRequest = txId -> {
            String runId = txId.split("-")[1];
            for (String part : List.of("/approvals", "/orders")) {
                duringRun.add(recon.handle("GET", "/demo/runs/" + runId + part, null).orElseThrow());
            }
        };

        String runId = startRun("standard");

        assertThat(duringRun).hasSize(8).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(409);
            Map<String, Object> answer = Json.object(Json.parse(reply.body()));
            assertThat(answer.get("status")).isEqualTo("running");
            assertThat(answer.get("complete")).isEqualTo(false);
            assertThat(answer).containsEntry("records", null).containsEntry("completeThrough", null);
        });
        Map<String, Object> meta = get(runId, "");
        for (String part : List.of("/approvals", "/orders")) {
            Map<String, Object> after = get(runId, part);
            assertThat(after.get("status")).isEqualTo("done");
            assertThat(after.get("complete")).isEqualTo(true);
            assertThat(after.get("completeThrough")).isEqualTo(meta.get("finishedAt"));
            assertThat(records(after)).hasSize(4);
        }
        ReconRuns.Reply unknown = recon.handle("GET", "/demo/runs/RNOPE/orders", null).orElseThrow();
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(Json.object(Json.parse(unknown.body()))).containsEntry("records", null).containsEntry("complete", false);
    }

    /**
     * EGMS-2061: status and completeness come from one read, so a run finishing mid-request never answers
     * {@code status: running} with {@code complete: true}. The window is tiny, so many runs are raced by several readers.
     */
    @Test
    void aReadRacingTheEndOfTheRunNeverSaysRunningAndComplete() throws InterruptedException {
        AtomicReference<String> runId = new AtomicReference<>();
        shop.onRequest = txId -> runId.set(txId.split("-")[1]);
        List<String> mixed = new CopyOnWriteArrayList<>();
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger completeReads = new AtomicInteger();
        List<Thread> readers = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            Thread reader = new Thread(() -> {
                while (!stop.get()) {
                    String id = runId.get();
                    if (id == null) {
                        Thread.onSpinWait();
                        continue;
                    }
                    for (String part : List.of("/approvals", "/orders")) {
                        ReconRuns.Reply reply = recon.handle("GET", "/demo/runs/" + id + part, null).orElseThrow();
                        Map<String, Object> answer = Json.object(Json.parse(reply.body()));
                        boolean running = "running".equals(answer.get("status"));
                        boolean complete = Boolean.TRUE.equals(answer.get("complete"));
                        if (running == complete || (reply.status() == 200) != complete) {
                            mixed.add(reply.status() + " " + reply.body());
                        }
                        if (complete) {
                            completeReads.incrementAndGet();
                        }
                    }
                }
            });
            reader.setDaemon(true);
            readers.add(reader);
            reader.start();
        }
        try {
            for (int run = 0; run < 150 && mixed.isEmpty(); run++) {
                startRun("standard");
            }
        } finally {
            stop.set(true);
            for (Thread reader : readers) {
                reader.join(10_000);
            }
        }

        assertThat(completeReads.get()).isPositive();
        assertThat(mixed).isEmpty();
    }

    @Test
    void theInvoiceDeskCannotReachTheApprovals() {
        for (Field field : InvoiceDesk.class.getDeclaredFields()) {
            assertThat(field.getType()).isNotIn(ApprovalLedger.class, Approval.class, ReconRuns.class);
        }
        for (Method method : InvoiceDesk.class.getDeclaredMethods()) {
            assertThat(Arrays.asList(method.getParameterTypes())).doesNotContain(ApprovalLedger.class, Approval.class);
        }
        ApprovalLedger ledger = new ApprovalLedger();
        Approval approval = new Approval("ORD-X-A", "SKU-201", 3, 10_000, "TRY", Instant.EPOCH);
        ledger.record(approval);
        assertThatThrownBy(() -> ledger.record(new Approval("ORD-X-A", "SKU-201", 2, 10_000, "TRY", Instant.EPOCH)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ledger.all()).containsExactly(approval);
    }

    @Test
    void exportsCarryNoScenarioNameOrExpectedFinding() {
        String runId = startRun("standard");
        for (String part : List.of("", "/approvals", "/orders", "/invoices")) {
            String body = recon.handle("GET", "/demo/runs/" + runId + part, null).orElseThrow().body();
            assertThat(body).doesNotContain("standard", "clean", "price-d", "expected", "missing", "duplicate");
        }
    }

    /** Criterion 1. */
    @Test
    void readTwiceGivesFourInvoicesFiveHundredLiraAndTheSameThreeProblems() {
        String runId = startRun("standard");
        clock.advance(DUE.plusSeconds(1));
        Map<String, Object> first = get(runId, "/invoices");
        Map<String, Object> second = get(runId, "/invoices");

        Result once = evaluate(runId, List.of(first), null);
        Result twice = evaluate(runId, List.of(first, second), null);

        for (Result result : List.of(once, twice)) {
            assertThat(result.orders()).isEqualTo(4);
            assertThat(result.distinctInvoices()).isEqualTo(4);
            assertThat(result.orderTotalKurus()).isEqualTo(50_000);
            assertThat(result.invoiceTotalKurus()).isEqualTo(50_000);
            assertThat(result.kinds("A")).containsExactly(Kind.COMMON_WRONG);
            assertThat(result.kinds("B")).containsExactly(Kind.MISSING);
            assertThat(result.kinds("C")).containsExactly(Kind.DUPLICATE);
            assertThat(result.kinds("D")).isEmpty();
            assertThat(result.problems()).hasSize(3);
        }
        assertThat(twice).isEqualTo(once);
    }

    /** Criterion 1, last sentence: a conflicting copy under one invoice id is shown, not resolved by the last value. */
    @Test
    void conflictingCopiesOfOneInvoiceIdAreShownNotOverwritten() {
        String runId = startRun("standard");
        clock.advance(DUE.plusSeconds(1));
        Map<String, Object> read = get(runId, "/invoices");
        Map<String, Object> tampered = Json.object(Json.parse(Json.write(read)));
        List<Object> rows = Json.array(tampered.get("records"));
        Json.object(rows.get(rows.size() - 1)).put("amountKurus", 9_900L);

        Result result = evaluate(runId, List.of(read, tampered), null);

        assertThat(result.kinds("D")).containsExactly(Kind.CONFLICT);
        assertThat(result.distinctInvoices()).isEqualTo(4);
        assertThat(result.invoiceTotalKurus()).isEqualTo(40_000);
        assertThat(result.kinds("A")).containsExactly(Kind.COMMON_WRONG);
        assertThat(result.kinds("C")).containsExactly(Kind.DUPLICATE);
    }

    /** Criterion 2. */
    @Test
    void hidingTheApprovalOfAOnlyInTheEvaluationCopyLeavesAConsistentButUnverified() {
        String runId = startRun("standard");
        clock.advance(DUE.plusSeconds(1));
        Map<String, Object> invoices = get(runId, "/invoices");

        Result result = evaluate(runId, List.of(invoices), "A");

        assertThat(result.kinds("A")).containsExactly(Kind.CONSISTENT_UNVERIFIED);
        assertThat(result.kinds("B")).containsExactly(Kind.MISSING);
        assertThat(result.kinds("C")).containsExactly(Kind.DUPLICATE);
        assertThat(records(get(runId, "/approvals"))).hasSize(4);
    }

    /** Criterion 3. */
    @Test
    void bIsPendingThenInsufficientWhenTheReadFailsThenMissingWhenCompleteAfterTheDueTime() {
        String runId = startRun("standard");

        Result early = evaluate(runId, List.of(get(runId, "/invoices")), null);
        assertThat(early.kinds("B")).containsExactly(Kind.PENDING);

        clock.advance(DUE.plusSeconds(1));
        Result cut = evaluate(runId, java.util.Collections.singletonList(null), null);
        assertThat(cut.kinds("B")).containsExactly(Kind.INSUFFICIENT);

        Result late = evaluate(runId, List.of(get(runId, "/invoices")), null);
        assertThat(late.kinds("B")).containsExactly(Kind.MISSING);

        Map<String, Object> earlyRead = Json.object(Json.parse(Json.write(get(runId, "/invoices"))));
        earlyRead.put("completeThrough", get(runId, "").get("startedAt"));
        Result shortRead = evaluate(runId, List.of(earlyRead), null);
        assertThat(shortRead.kinds("B")).containsExactly(Kind.INSUFFICIENT);
    }

    /** Criterion 3 and delivery 4: a restarted invoicing process does not answer with an empty, complete list. */
    @Test
    void aRunLostWithARestartIsUnknownNotAnEmptyCompleteList() {
        String runId = startRun("standard");
        clock.advance(DUE.plusSeconds(1));
        ReconRuns restarted = new ReconRuns(ShopOrders.http(shop.url()), clock, DUE);

        ReconRuns.Reply reply = restarted.handle("GET", "/demo/runs/" + runId + "/invoices", null).orElseThrow();
        Map<String, Object> answer = Json.object(Json.parse(reply.body()));

        assertThat(reply.status()).isEqualTo(404);
        assertThat(answer.get("status")).isEqualTo("unknown");
        assertThat(answer.get("records")).isNull();
        assertThat(answer.get("completeThrough")).isNull();
        Result result = evaluate(runId, List.of(answer), null);
        assertThat(result.kinds("B")).containsExactly(Kind.INSUFFICIENT);
    }

    /** Delivery 4: while the driver is still sending, the feed is complete only up to the last processed delivery. */
    @Test
    void anOpenRunIsCollectingAndCompleteOnlyUpToItsLastDelivery() {
        InvoiceDesk desk = new InvoiceDesk(clock);
        desk.open("R1", Map.of("SKU-201", 10_000L), "TRY");
        desk.issue("R1", new OrderReceipt("ORD-R1-A", 201, 1, 1L, "SKU-201", 2, "2026-06-06", clock.instant(), null));
        clock.advance(Duration.ofMinutes(10));

        Map<String, Object> feed = desk.read("R1").orElseThrow();

        assertThat(feed.get("status")).isEqualTo("collecting");
        assertThat(Instant.parse((String) feed.get("completeThrough"))).isBefore(Instant.parse((String) feed.get("asOf")).minusSeconds(599));
        desk.seal("R1");
        Map<String, Object> sealed = desk.read("R1").orElseThrow();
        assertThat(sealed.get("status")).isEqualTo("complete");
        assertThat(sealed.get("completeThrough")).isEqualTo(sealed.get("asOf"));
    }

    /** Criterion 4. */
    @Test
    void dPricedAtNinetyInEveryCopyShowsTenLiraAndTheResentInvoiceIsNotASecondOne() {
        String runId = startRun("price-d");
        clock.advance(DUE.plusSeconds(1));
        Map<String, Object> invoices = get(runId, "/invoices");
        List<Map<String, Object>> dCopies = records(invoices).stream().filter(r -> ((String) r.get("txId")).endsWith("-D")).toList();
        assertThat(dCopies).hasSize(2).extracting(r -> r.get("amountKurus")).containsOnly(9_000L);
        assertThat(dCopies).extracting(r -> r.get("invoiceId")).containsOnly(dCopies.get(0).get("invoiceId"));

        Result result = evaluate(runId, List.of(invoices, get(runId, "/invoices")), null);

        assertThat(result.kinds("D")).containsExactly(Kind.AMOUNT_DIFF);
        assertThat(result.findings()).filteredOn(f -> f.kind() == Kind.AMOUNT_DIFF).singleElement()
                .satisfies(f -> assertThat(f.diffKurus()).isEqualTo(1_000));
        assertThat(result.distinctInvoices()).isEqualTo(4);
        assertThat(result.invoiceTotalKurus()).isEqualTo(49_000);
    }

    /** Criterion 5. */
    @Test
    void theCleanRunHasNoProblemAndKeepsTheFirstRunsEvidence() {
        String first = startRun("standard");
        clock.advance(DUE.plusSeconds(1));
        Map<String, String> before = snapshot(first);

        String clean = startRun("clean");
        clock.advance(DUE.plusSeconds(1));
        Result result = evaluate(clean, List.of(get(clean, "/invoices"), get(clean, "/invoices")), null);

        assertThat(clean).isNotEqualTo(first);
        assertThat(records(get(clean, "/orders"))).extracting(o -> o.get("qty")).containsExactly(3L, 1L, 1L, 1L);
        assertThat(result.orders()).isEqualTo(4);
        assertThat(result.distinctInvoices()).isEqualTo(4);
        assertThat(result.orderTotalKurus()).isEqualTo(60_000);
        assertThat(result.invoiceTotalKurus()).isEqualTo(60_000);
        assertThat(result.findings()).isEmpty();
        Map<String, String> after = snapshot(first);
        assertThat(after.get("approvals")).isEqualTo(before.get("approvals"));
        assertThat(after.get("orders")).isEqualTo(before.get("orders"));
        assertThat(after.get("records")).isEqualTo(before.get("records"));
        assertThat(evaluate(first, List.of(get(first, "/invoices")), null).problems()).hasSize(3);
    }

    @Test
    void aFailedOrderIsRecordedWithItsErrorAndGetsNoInvoice() throws IOException {
        ReconRuns down = new ReconRuns((txId, body) -> {
            throw new IOException("connection refused");
        }, clock, DUE);
        Map<String, Object> started = Json.object(Json.parse(down.handle("POST", "/demo/runs", null).orElseThrow().body()));
        String runId = (String) started.get("runId");

        assertThat(started.get("status")).isEqualTo("failed");
        List<Map<String, Object>> orders = records(Json.object(Json.parse(down.handle("GET", "/demo/runs/" + runId + "/orders", null).orElseThrow().body())));
        assertThat(orders).extracting(o -> o.get("attempts")).containsOnly((long) ReconRuns.MAX_ATTEMPTS);
        assertThat(orders).extracting(o -> o.get("qty")).containsOnlyNulls();
        assertThat(orders.get(0).get("error")).asString().contains("connection refused");
        assertThat(records(Json.object(Json.parse(down.handle("GET", "/demo/runs/" + runId + "/invoices", null).orElseThrow().body())))).isEmpty();
        assertThat(down.handle("POST", "/demo/runs", "scenario=nope").orElseThrow().status()).isEqualTo(400);
        assertThat(down.handle("GET", "/api/status", null)).isEmpty();
    }

    private String startRun(String scenario) {
        ReconRuns.Reply reply = recon.handle("POST", "/demo/runs", "scenario=" + scenario).orElseThrow();
        assertThat(reply.status()).isEqualTo(201);
        Map<String, Object> started = Json.object(Json.parse(reply.body()));
        assertThat(started.get("scenario")).isEqualTo(scenario);
        assertThat(started.get("status")).isEqualTo("done");
        return (String) started.get("runId");
    }

    private Map<String, Object> get(String runId, String part) {
        ReconRuns.Reply reply = recon.handle("GET", "/demo/runs/" + runId + part, null).orElseThrow();
        assertThat(reply.status()).isEqualTo(200);
        return Json.object(Json.parse(reply.body()));
    }

    private Result evaluate(String runId, List<Map<String, Object>> invoiceReads, String hideApprovalOf) {
        List<Map<String, Object>> approvals = new ArrayList<>(records(get(runId, "/approvals")));
        if (hideApprovalOf != null) {
            approvals.removeIf(a -> ((String) a.get("txId")).endsWith("-" + hideApprovalOf));
        }
        return ReferenceEvaluator.evaluate(get(runId, ""), approvals, records(get(runId, "/orders")), invoiceReads,
                clock.instant());
    }

    private Map<String, String> snapshot(String runId) {
        Map<String, String> snapshot = new LinkedHashMap<>();
        snapshot.put("approvals", Json.write(get(runId, "/approvals")));
        snapshot.put("orders", Json.write(get(runId, "/orders")));
        snapshot.put("records", Json.write(get(runId, "/invoices").get("records")));
        return snapshot;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> records(Map<String, Object> export) {
        return (List<Map<String, Object>>) (List<?>) Json.array(export.get("records"));
    }
}
