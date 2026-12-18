package com.krosera.demoshop.order;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Spreads a partial refund back over the installments the order was paid in. */
final class RefundSplitter {

    private RefundSplitter() {
    }

    static List<BigDecimal> split(BigDecimal amount, int installments) {
        BigDecimal per = amount.divide(BigDecimal.valueOf(installments));
        List<BigDecimal> parts = new ArrayList<>(installments);
        for (int i = 0; i < installments; i++) {
            parts.add(per);
        }
        return parts;
    }
}
