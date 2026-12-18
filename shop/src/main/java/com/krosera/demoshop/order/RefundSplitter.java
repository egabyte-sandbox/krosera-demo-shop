package com.krosera.demoshop.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Spreads a partial refund back over the installments the order was paid in. */
final class RefundSplitter {

    private RefundSplitter() {
    }

    /** Equal parts rounded down to cents; the last installment takes the remainder, so the parts add up exactly. */
    static List<BigDecimal> split(BigDecimal amount, int installments) {
        BigDecimal per = amount.divide(BigDecimal.valueOf(installments), 2, RoundingMode.DOWN);
        List<BigDecimal> parts = new ArrayList<>(installments);
        for (int i = 0; i < installments - 1; i++) {
            parts.add(per);
        }
        parts.add(amount.subtract(per.multiply(BigDecimal.valueOf(installments - 1))));
        return parts;
    }
}
