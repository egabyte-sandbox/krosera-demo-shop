package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.order.RefundRequest;
import org.junit.jupiter.api.Test;

/** A partial refund that does not divide evenly over the installments completes; the parts add up to the amount. */
class RefundSplitTest extends ShopHarness {

    @Test
    void unevenPartialRefundCompletes() {
        var response = post("/api/orders/6101/refund", new RefundRequest("RF-S1", "partial", "100.00", 3));
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("\"installments\":[\"33.33\",\"33.33\",\"33.34\"]");
    }
}
