package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.order.RefundRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** EGMS-3195: under the "test" profile the console carries the structured records, one JSON object per line. */
@ExtendWith(OutputCaptureExtension.class)
class StructuredRecordsTest extends ShopHarness {

    @Test
    void aCompletedRefundPrintsItsEvidenceFields(CapturedOutput output) {
        assertThat(post("/api/orders/5101/refund", new RefundRequest("RF-E1", "partial", "20.00", 2)).getStatusCode().value()).isEqualTo(200);
        JsonMapper json = JsonMapper.builder().build();
        List<JsonNode> records = output.getOut().lines().filter(l -> l.startsWith("{")).map(json::readTree)
                .filter(r -> r.path("_refund_id").asString("").equals("RF-E1")).toList();
        assertThat(records).isNotEmpty().allSatisfy(r -> {
            assertThat(r.path("_http_route").asString("")).isEqualTo("/api/orders/{id}/refund");
            assertThat(r.path("_http_request_method").asString("")).isEqualTo("POST");
            assertThat(r.path("_business_tx_id").asString("")).isEqualTo("ORD-5101");
            assertThat(r.path("_version").asString("")).isNotBlank();
            assertThat(r.path("_commit").asString("")).isNotBlank();
        });
        assertThat(records).filteredOn(r -> r.path("_refund_status").asString("").equals("completed")).hasSize(1);
    }
}
