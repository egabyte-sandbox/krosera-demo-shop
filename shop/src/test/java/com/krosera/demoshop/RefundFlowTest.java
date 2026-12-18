package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.order.RefundController;
import com.krosera.demoshop.order.RefundRequest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;

/** EGMS-1954: refund records carry refund_id, refund_type and (only once, on completion) refund_status=completed. */
class RefundFlowTest extends ShopHarness {

    private final Logger root = (Logger) LoggerFactory.getLogger("ROOT");
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void capture() {
        logs = new ListAppender<>();
        logs.list = new CopyOnWriteArrayList<>();
        logs.start();
        root.addAppender(logs);
    }

    @AfterEach
    void release() {
        root.detachAppender(logs);
    }

    private ResponseEntity<String> refund(long order, RefundRequest body, String outcome) {
        var request = http.post().uri("/api/orders/{id}/refund", order).body(body);
        if (outcome != null) {
            request = request.header(RefundController.OUTCOME_HEADER, outcome);
        }
        return request.retrieve().toEntity(String.class);
    }

    private List<Map<String, String>> recordsOf(String refundId) {
        return logs.list.stream().map(ILoggingEvent::getMDCPropertyMap)
                .filter(m -> refundId.equals(m.get("refund_id"))).toList();
    }

    private long completions(String refundId) {
        return recordsOf(refundId).stream().filter(m -> "completed".equals(m.get("refund_status"))).count();
    }

    @Test
    void partialRefundCompletesWithItsFields() {
        var response = refund(5001, new RefundRequest("RF-T1", "partial", "120.00", 4), null);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("\"status\":\"completed\"").contains("30.00");
        assertThat(recordsOf("RF-T1")).isNotEmpty().allSatisfy(m -> assertThat(m)
                .containsEntry("refund_type", "partial")
                .containsEntry("http_route", "/api/orders/{id}/refund")
                .containsEntry("http_request_method", "POST")
                .containsEntry("business_tx_id", "ORD-5001"));
        assertThat(completions("RF-T1")).isEqualTo(1);
    }

    @Test
    void fullRefundIsTypedFull() {
        assertThat(refund(5002, new RefundRequest("RF-T2", "full", "99.99", 3), null).getStatusCode().value()).isEqualTo(200);
        assertThat(recordsOf("RF-T2")).allSatisfy(m -> assertThat(m).containsEntry("refund_type", "full"));
        assertThat(completions("RF-T2")).isEqualTo(1);
    }

    @Test
    void retryAfterADeclineKeepsTheIdAndCompletesOnce() {
        assertThat(refund(5003, new RefundRequest("RF-T3", "partial", "40.00", 2), "fail").getStatusCode().value()).isEqualTo(502);
        assertThat(completions("RF-T3")).isZero();
        assertThat(refund(5003, new RefundRequest("RF-T3", "partial", "40.00", 2), null).getStatusCode().value()).isEqualTo(200);
        assertThat(refund(5003, new RefundRequest("RF-T3", "partial", "40.00", 2), null).getBody()).contains("\"replayed\":true");
        assertThat(completions("RF-T3")).isEqualTo(1);
    }

    @Test
    void stalledRefundHasNoCompletionRecord() {
        var response = refund(5004, new RefundRequest("RF-T4", "partial", "15.00", 1), "stall");
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        assertThat(response.getBody()).contains("\"status\":\"pending\"");
        assertThat(recordsOf("RF-T4")).isNotEmpty();
        assertThat(completions("RF-T4")).isZero();
    }

    @Test
    void assignsAnIdWhenTheClientSendsNone() {
        var response = refund(5005, new RefundRequest(null, "partial", "10.00", 2), null);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).containsPattern("\"refundId\":\"RF-[0-9a-f]{12}\"");
    }

    @Test
    void rejectsBadInput() {
        assertThat(refund(5006, new RefundRequest(null, "half", "10.00", 1), null).getStatusCode().value()).isEqualTo(400);
        assertThat(refund(5006, new RefundRequest(null, "partial", "10.001", 1), null).getStatusCode().value()).isEqualTo(400);
        assertThat(refund(5006, new RefundRequest(null, "partial", "10.00", 0), null).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void refundScenarioIsOffByDefault() {
        assertThat(get("/demo/api/refund-scenario").getBody()).contains("\"active\":false");
    }
}
