package com.krosera.demoshop.control.recon;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Test-only reference evaluator of the reconciliation demo. It reads only the exports (run metadata, approvals,
 * order receipts, any number of invoice reads) and decides per business transaction. The demo itself never sees
 * these decisions.
 * <ul>
 *   <li>Invoices are deduplicated by invoice id across deliveries and reads; different invoice ids of one order are
 *   kept. Two different versions under one invoice id are a {@link Kind#CONFLICT}: neither is picked.</li>
 *   <li>No invoice: {@link Kind#PENDING} before the due time, {@link Kind#MISSING} once a usable read is complete
 *   past the due time, otherwise {@link Kind#INSUFFICIENT} (read failed, run unknown, or completeness short).</li>
 *   <li>More than one invoice: {@link Kind#DUPLICATE}. One invoice whose amount differs from the order amount:
 *   {@link Kind#AMOUNT_DIFF}.</li>
 *   <li>Approval present and its quantity differs from the order while the invoices follow the order:
 *   {@link Kind#COMMON_WRONG}. Approval absent and order and invoice agree: {@link Kind#CONSISTENT_UNVERIFIED}.</li>
 * </ul>
 */
final class ReferenceEvaluator {

    enum Kind {
        /** Sipariş ve fatura aynı yanlışı taşıyor (both follow the order, the approval says otherwise). */
        COMMON_WRONG(true),
        /** Eksik fatura: due time passed and the invoice records are complete past it. */
        MISSING(true),
        /** Mükerrer fatura: more than one different invoice for one order. */
        DUPLICATE(true),
        /** Tutar farkı between order and invoice. */
        AMOUNT_DIFF(true),
        /** Çelişki: one invoice id delivered with different contents. */
        CONFLICT(true),
        /** Bekleniyor: no invoice yet, due time not reached. */
        PENDING(false),
        /** Veri yetersiz: no invoice and the records cannot show it is missing. */
        INSUFFICIENT(false),
        /** Sipariş ve fatura uyumlu, doğruluk için veri yetersiz (no approval to check against). */
        CONSISTENT_UNVERIFIED(false);

        final boolean problem;

        Kind(boolean problem) {
            this.problem = problem;
        }
    }

    record Finding(String txId, Kind kind, long diffKurus) {
    }

    record Result(int orders, int distinctInvoices, long orderTotalKurus, long invoiceTotalKurus,
                  Map<String, List<Kind>> byTx, List<Finding> findings) {

        List<Finding> problems() {
            return findings.stream().filter(f -> f.kind().problem).toList();
        }

        List<Kind> kinds(String letter) {
            return byTx.entrySet().stream().filter(e -> e.getKey().endsWith("-" + letter)).findFirst()
                    .map(Map.Entry::getValue).orElseThrow();
        }
    }

    private ReferenceEvaluator() {
    }

    /**
     * @param invoiceReads each element is one read of {@code /invoices}: the parsed answer, or {@code null} when the
     *                     read failed (access cut)
     */
    @SuppressWarnings("unchecked")
    static Result evaluate(Map<String, Object> meta, List<Map<String, Object>> approvals, List<Map<String, Object>> orders,
            List<Map<String, Object>> invoiceReads, Instant now) {
        Map<String, Object> prices = (Map<String, Object>) meta.get("priceListKurus");
        long dueSeconds = ((Number) meta.get("invoiceDueSeconds")).longValue();

        Instant completeThrough = null;
        Map<String, Set<Map<String, Object>>> versions = new LinkedHashMap<>();
        for (Map<String, Object> read : invoiceReads) {
            if (read == null || read.get("records") == null) {
                continue;
            }
            String status = (String) read.get("status");
            if (status.equals("complete") || status.equals("collecting")) {
                Instant through = Instant.parse((String) read.get("completeThrough"));
                if (completeThrough == null || through.isAfter(completeThrough)) {
                    completeThrough = through;
                }
            }
            for (Object record : (List<Object>) read.get("records")) {
                Map<String, Object> r = (Map<String, Object>) record;
                Map<String, Object> content = new TreeMap<>();
                for (String key : List.of("txId", "sku", "qty", "amountKurus", "currency")) {
                    content.put(key, r.get(key));
                }
                versions.computeIfAbsent((String) r.get("invoiceId"), id -> new LinkedHashSet<>()).add(content);
            }
        }

        Map<String, Map<String, Object>> approvalByTx = new LinkedHashMap<>();
        for (Map<String, Object> approval : approvals) {
            approvalByTx.put((String) approval.get("txId"), approval);
        }

        List<Finding> findings = new ArrayList<>();
        Map<String, List<Kind>> byTx = new LinkedHashMap<>();
        long orderTotal = 0;
        long invoiceTotal = 0;
        int orderCount = 0;
        Set<String> invoiceIds = new LinkedHashSet<>();
        for (Map<String, Object> order : orders) {
            if (((Number) order.get("httpStatus")).intValue() != 201) {
                continue;
            }
            orderCount++;
            String txId = (String) order.get("txId");
            int qty = ((Number) order.get("qty")).intValue();
            long orderAmount = qty * ((Number) prices.get(order.get("sku"))).longValue();
            orderTotal += orderAmount;
            List<Kind> kinds = new ArrayList<>();

            List<Map<String, Object>> invoices = new ArrayList<>();
            boolean conflict = false;
            for (Map.Entry<String, Set<Map<String, Object>>> entry : versions.entrySet()) {
                boolean ours = entry.getValue().stream().anyMatch(v -> txId.equals(v.get("txId")));
                if (!ours) {
                    continue;
                }
                invoiceIds.add(entry.getKey());
                if (entry.getValue().size() > 1) {
                    conflict = true;
                } else {
                    invoices.add(entry.getValue().iterator().next());
                }
            }
            if (conflict) {
                kinds.add(Kind.CONFLICT);
            }
            long invoiceSum = invoices.stream().mapToLong(i -> ((Number) i.get("amountKurus")).longValue()).sum();
            invoiceTotal += invoiceSum;

            if (invoices.isEmpty() && !conflict) {
                Instant due = Instant.parse((String) order.get("receivedAt")).plusSeconds(dueSeconds);
                if (now.isBefore(due)) {
                    kinds.add(Kind.PENDING);
                } else if (completeThrough != null && !completeThrough.isBefore(due)) {
                    kinds.add(Kind.MISSING);
                } else {
                    kinds.add(Kind.INSUFFICIENT);
                }
            } else if (!invoices.isEmpty()) {
                if (invoices.size() > 1) {
                    kinds.add(Kind.DUPLICATE);
                } else if (invoiceSum != orderAmount) {
                    kinds.add(Kind.AMOUNT_DIFF);
                }
                boolean followOrder = invoices.stream().allMatch(i -> ((Number) i.get("qty")).intValue() == qty);
                Map<String, Object> approval = approvalByTx.get(txId);
                if (approval == null) {
                    if (invoices.size() == 1 && followOrder && invoiceSum == orderAmount) {
                        kinds.add(Kind.CONSISTENT_UNVERIFIED);
                    }
                } else if (((Number) approval.get("qty")).intValue() != qty && followOrder) {
                    kinds.add(Kind.COMMON_WRONG);
                }
            }
            for (Kind kind : kinds) {
                findings.add(new Finding(txId, kind, kind == Kind.AMOUNT_DIFF ? orderAmount - invoiceSum : 0));
            }
            byTx.put(txId, kinds);
        }
        return new Result(orderCount, invoiceIds.size(), orderTotal, invoiceTotal, byTx, findings);
    }
}
