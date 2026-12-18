package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.logging.BusinessTx;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;

/**
 * The part of {@code POST /api/orders} the reconciliation demo (control module, EGMS-1502) relies on: HTTP 201 whose
 * body carries the order id, the ISO delivery date and each item's {@code sku} and {@code qty} as sent, and the
 * business transaction id from the header on the request's log line.
 */
class OrderResponseContractTest extends ShopHarness {

    @Test
    void createdOrderEchoesTheQuantityPerProduct() {
        Logger root = (Logger) LoggerFactory.getLogger("ROOT");
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
        try {
            String body = """
                    {"customer":"recon-demo","address":"12 Market Street, Springfield","deliveryDate":"06/06/2026",
                     "items":[{"sku":"SKU-201","qty":2}]}""";
            ResponseEntity<String> response = http.post().uri("/api/orders")
                    .header(BusinessTx.HEADER, "ORD-RTEST-A")
                    .header("Content-Type", "application/json")
                    .body(body).retrieve().toEntity(String.class);

            assertThat(response.getStatusCode().value()).isEqualTo(201);
            assertThat(response.getBody()).containsPattern(Pattern.compile("\"id\":\\d+"))
                    .contains("\"deliveryDate\":\"2026-06-06\"")
                    .contains("\"items\":[{\"sku\":\"SKU-201\",\"qty\":2}]");
            assertThat(logs.list).filteredOn(e -> e.getFormattedMessage().contains("/api/orders ->")).singleElement()
                    .satisfies(e -> assertThat(e.getMDCPropertyMap()).containsEntry("business_tx_id", "ORD-RTEST-A"));
        } finally {
            root.detachAppender(logs);
        }
    }
}
