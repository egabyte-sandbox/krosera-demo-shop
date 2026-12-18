package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.order.RefundRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * EGMS-1954 refund scenario (not one of the eight catalog bugs): a partial refund that cannot be spread evenly over
 * the installments fails. Describes the buggy baseline, so it runs only with {@code -Pcatalog}.
 */
@Tag("catalog")
@ExtendWith(OutputCaptureExtension.class)
class RefundBugCatalogTest extends ShopHarness {

    @Test
    void partialRefundOverThreeInstallments(CapturedOutput out) {
        var response = post("/api/orders/6001/refund", new RefundRequest("RF-C1", "partial", "100.00", 3));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("java.lang.ArithmeticException").contains("RefundSplitter");
    }

    @Test
    void evenPartialAndFullRefundsWork() {
        assertThat(post("/api/orders/6002/refund", new RefundRequest("RF-C2", "partial", "99.00", 3)).getStatusCode().value()).isEqualTo(200);
        assertThat(post("/api/orders/6003/refund", new RefundRequest("RF-C3", "full", "100.00", 3)).getStatusCode().value()).isEqualTo(200);
    }
}
