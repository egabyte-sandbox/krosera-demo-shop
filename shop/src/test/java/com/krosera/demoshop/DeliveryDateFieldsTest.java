package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.logging.BusinessTx;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;

/**
 * EGMS-1493: the request's log lines carry the delivery date as the form sent it ({@code delivery_date_input}) and, when
 * the order is accepted, the date the order was created with ({@code delivery_date}, ISO). The log platform compares the
 * two against an approved rule to find a wrong result that looks like a success. The assertions follow the response,
 * not the parser, so they hold for the buggy and the fixed version alike.
 */
class DeliveryDateFieldsTest extends ShopHarness {

    private static final Pattern DELIVERY = Pattern.compile("\"deliveryDate\":\"([0-9-]+)\"");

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

    @Test
    void acceptedOrderCarriesTheInputAndTheDateItWasCreatedWith() {
        ResponseEntity<String> response = order("ORD-DDTEST-A", "12/05/2026");

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        Matcher delivery = DELIVERY.matcher(response.getBody());
        assertThat(delivery.find()).isTrue();
        assertThat(lines("ORD-DDTEST-A")).filteredOn(e -> e.getFormattedMessage().contains("/api/orders ->"))
                .singleElement().satisfies(e -> assertThat(e.getMDCPropertyMap())
                        .containsEntry("delivery_date_input", "12/05/2026")
                        .containsEntry("delivery_date", delivery.group(1)));
        assertThat(lines("ORD-DDTEST-A")).filteredOn(e -> e.getFormattedMessage().startsWith("Order "))
                .singleElement().satisfies(e -> assertThat(e.getMDCPropertyMap())
                        .containsEntry("delivery_date", delivery.group(1)));
    }

    @Test
    void rejectedDateStillReachesTheErrorRecord() {
        ResponseEntity<String> response = order("ORD-DDTEST-B", "not-a-date");

        assertThat(response.getStatusCode().is2xxSuccessful()).isFalse();
        assertThat(lines("ORD-DDTEST-B")).filteredOn(e -> e.getLevel() == Level.ERROR).singleElement()
                .satisfies(e -> assertThat(e.getMDCPropertyMap())
                        .containsEntry("delivery_date_input", "not-a-date")
                        .doesNotContainKey("delivery_date"));
    }

    @Test
    void inputOutsideTheDateAlphabetIsNotLogged() {
        order("ORD-DDTEST-C", "12/05/2026\nforged=1");
        order("ORD-DDTEST-D", "1".repeat(33));

        assertThat(lines("ORD-DDTEST-C")).isNotEmpty().allSatisfy(e -> assertThat(e.getMDCPropertyMap())
                .doesNotContainKey("delivery_date_input"));
        assertThat(lines("ORD-DDTEST-D")).isNotEmpty().allSatisfy(e -> assertThat(e.getMDCPropertyMap())
                .doesNotContainKey("delivery_date_input"));
    }

    private ResponseEntity<String> order(String businessTx, String deliveryDate) {
        Map<String, Object> body = Map.of("customer", "ddtest", "address", "12 Market Street", "deliveryDate", deliveryDate,
                "items", List.of(Map.of("sku", "SKU-001", "qty", 1)));
        return http.post().uri("/api/orders").header(BusinessTx.HEADER, businessTx).body(body).retrieve()
                .toEntity(String.class);
    }

    private List<ILoggingEvent> lines(String businessTx) {
        return logs.list.stream().filter(e -> businessTx.equals(e.getMDCPropertyMap().get(BusinessTx.MDC_KEY))).toList();
    }
}
