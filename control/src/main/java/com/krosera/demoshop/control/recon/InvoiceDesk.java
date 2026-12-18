package com.krosera.demoshop.control.recon;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The sample invoicing component (in memory, per run). It sees only order receipts: product and quantity from the
 * shop's order response, priced with its own scenario tariff. It is never given the approval ledger.
 * <p>
 * Every delivery is kept as delivered, so a re-sent invoice shows up twice in the feed with the same invoice id;
 * deduplicating is the reader's job. Completeness is explicit: while the driver is still sending, the feed is complete
 * up to the last processed delivery; once the driver seals the run, nothing more can arrive and the feed is complete up
 * to the moment of the read. Neither depends on how many invoices were expected. A run this process does not hold
 * (never started here, evicted, or lost with a restart) is reported as unknown, never as an empty complete list.
 */
final class InvoiceDesk {

    static final int MAX_RUNS = 50;

    private final Clock clock;
    private final Instant processStartedAt;
    private final Map<String, Book> books = new LinkedHashMap<>();

    InvoiceDesk(Clock clock) {
        this.clock = clock;
        this.processStartedAt = clock.instant();
    }

    synchronized void open(String runId, Map<String, Long> tariffKurus, String currency) {
        if (books.containsKey(runId)) {
            throw new IllegalStateException("run " + runId + " already open");
        }
        books.put(runId, new Book(runId, Map.copyOf(tariffKurus), currency, clock.instant()));
        while (books.size() > MAX_RUNS) {
            books.remove(books.keySet().iterator().next());
        }
    }

    /** Issues a new invoice for the ordered product and quantity, and delivers it once. Returns its id. */
    synchronized String issue(String runId, OrderReceipt receipt) {
        Book book = book(runId);
        Long price = book.tariff.get(receipt.sku());
        if (price == null) {
            throw new IllegalStateException("no tariff for " + receipt.sku());
        }
        String invoiceId = "INV-" + runId + "-" + (book.issued.size() + 1);
        Invoice invoice = new Invoice(invoiceId, receipt.txId(), receipt.sku(), receipt.qty(), price * receipt.qty(),
                book.currency, clock.instant());
        book.issued.put(invoiceId, invoice);
        book.deliver(invoice, clock.instant());
        return invoiceId;
    }

    /** Sends an already issued invoice again, unchanged (an at-least-once channel). */
    synchronized void redeliver(String runId, String invoiceId) {
        Book book = book(runId);
        Invoice invoice = book.issued.get(invoiceId);
        if (invoice == null) {
            throw new IllegalStateException("unknown invoice " + invoiceId);
        }
        book.deliver(invoice, clock.instant());
    }

    /** The driver will send nothing more for this run. */
    synchronized void seal(String runId) {
        Book book = book(runId);
        if (book.sealedAt == null) {
            book.sealedAt = clock.instant();
        }
    }

    synchronized Optional<Map<String, Object>> read(String runId) {
        Book book = books.get(runId);
        if (book == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("runId", runId);
        json.put("status", book.sealedAt == null ? "collecting" : "complete");
        json.put("completeThrough", (book.sealedAt == null ? book.watermark : now).toString());
        json.put("asOf", now.toString());
        List<Object> records = new ArrayList<>();
        for (Delivery delivery : book.deliveries) {
            records.add(delivery.toJson());
        }
        json.put("records", records);
        return Optional.of(json);
    }

    Map<String, Object> unknown(String runId) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("runId", runId);
        json.put("status", "unknown");
        json.put("completeThrough", null);
        json.put("asOf", clock.instant().toString());
        json.put("records", null);
        json.put("processStartedAt", processStartedAt.toString());
        json.put("reason", "this invoicing process does not hold the run (never started here, evicted, or lost with a"
                + " restart); its invoices cannot be listed");
        return json;
    }

    private Book book(String runId) {
        Book book = books.get(runId);
        if (book == null) {
            throw new IllegalStateException("run " + runId + " not open");
        }
        return book;
    }

    record Invoice(String invoiceId, String txId, String sku, int qty, long amountKurus, String currency,
                   Instant issuedAt) {
    }

    private record Delivery(int seq, Instant deliveredAt, Invoice invoice) {

        Map<String, Object> toJson() {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("deliverySeq", seq);
            json.put("deliveredAt", deliveredAt.toString());
            json.put("txId", invoice.txId());
            json.put("invoiceId", invoice.invoiceId());
            json.put("sku", invoice.sku());
            json.put("qty", invoice.qty());
            json.put("amountKurus", invoice.amountKurus());
            json.put("currency", invoice.currency());
            json.put("issuedAt", invoice.issuedAt().toString());
            return json;
        }
    }

    private static final class Book {
        final String runId;
        final Map<String, Long> tariff;
        final String currency;
        final Map<String, Invoice> issued = new LinkedHashMap<>();
        final List<Delivery> deliveries = new ArrayList<>();
        Instant watermark;
        Instant sealedAt;

        Book(String runId, Map<String, Long> tariff, String currency, Instant openedAt) {
            this.runId = runId;
            this.tariff = tariff;
            this.currency = currency;
            this.watermark = openedAt;
        }

        void deliver(Invoice invoice, Instant at) {
            deliveries.add(new Delivery(deliveries.size() + 1, at, invoice));
            watermark = at;
        }
    }
}
