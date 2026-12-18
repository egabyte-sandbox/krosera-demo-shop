package com.krosera.demoshop.control.recon;

import java.util.Arrays;
import java.util.List;

/**
 * Fixed data of the reconciliation demo: four business transactions A-D, one product each, unit price 100 TL.
 * What deviates is decided here, in the driver: the shop and the invoice desk behave normally.
 * <ul>
 *   <li>{@code standard}: A approved 3, ordered 2 (the driver changes the quantity after the approval), one invoice
 *   for 2; B no invoice; C two different invoices; D one invoice delivered twice.</li>
 *   <li>{@code clean}: the healthy run. A ordered 3, B, C and D one invoice each (D still delivered twice).</li>
 *   <li>{@code price-d}: as {@code standard}, but the invoice desk's tariff prices D's product at 90 TL.</li>
 * </ul>
 * The expected findings are not part of this class or of any export; they live in the tests only.
 */
enum Scenario {

    STANDARD("standard", 2, 0, 2, 10_000),
    CLEAN("clean", 3, 1, 1, 10_000),
    PRICE_D("price-d", 2, 0, 2, 9_000);

    static final long UNIT_PRICE_KURUS = 10_000;
    static final String CURRENCY = "TRY";
    static final List<Tx> TRANSACTIONS = List.of(
            new Tx("A", "SKU-201", 3),
            new Tx("B", "SKU-202", 1),
            new Tx("C", "SKU-203", 1),
            new Tx("D", "SKU-204", 1));

    final String id;
    private final int orderedQtyA;
    private final int invoicesB;
    private final int invoicesC;
    private final long invoicePriceD;

    Scenario(String id, int orderedQtyA, int invoicesB, int invoicesC, long invoicePriceD) {
        this.id = id;
        this.orderedQtyA = orderedQtyA;
        this.invoicesB = invoicesB;
        this.invoicesC = invoicesC;
        this.invoicePriceD = invoicePriceD;
    }

    static Scenario of(String id) {
        return Arrays.stream(values()).filter(s -> s.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown scenario " + id + " (standard, clean, price-d)"));
    }

    /** Quantity the driver puts into the order request, after the approval was written. */
    int orderedQty(Tx tx) {
        return tx.letter().equals("A") ? orderedQtyA : tx.approvedQty();
    }

    /** How many different invoices the driver asks the desk to issue for the transaction. */
    int invoices(Tx tx) {
        return switch (tx.letter()) {
            case "B" -> invoicesB;
            case "C" -> invoicesC;
            default -> 1;
        };
    }

    /** Whether the driver sends each invoice of the transaction a second time, unchanged. */
    boolean redeliver(Tx tx) {
        return tx.letter().equals("D");
    }

    /** The invoice desk's tariff (its own price source, not the approval). */
    long invoicePrice(Tx tx) {
        return tx.letter().equals("D") ? invoicePriceD : UNIT_PRICE_KURUS;
    }

    record Tx(String letter, String sku, int approvedQty) {
    }
}
