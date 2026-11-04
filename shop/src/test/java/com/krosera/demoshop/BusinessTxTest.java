package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.logging.BusinessTx;
import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.payment.CheckoutController;
import com.krosera.demoshop.user.UserController;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;

/** business_tx_id (book K-37) is added to the request log lines; existing fields stay. */
class BusinessTxTest extends ShopHarness {

    private final Logger root = (Logger) LoggerFactory.getLogger("ROOT");
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void capture() {
        logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
    }

    @AfterEach
    void release() {
        root.detachAppender(logs);
    }

    private Optional<ILoggingEvent> accessLine(String uri) {
        return logs.list.stream().filter(e -> e.getFormattedMessage().contains(uri + " ->")).findFirst();
    }

    private ResponseEntity<String> postWithTx(String uri, String txId, Object body) {
        return http.post().uri(uri).header(BusinessTx.HEADER, txId).header("X-Request-Id", "req-t1").body(body)
                .retrieve().toEntity(String.class);
    }

    @Test
    void headerValueIsLoggedEvenWhenTheRequestFails() {
        var order = new OrderRequest("ada", "12 Market Street", "not-a-date", List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(postWithTx("/api/orders", "ORD-777001", order).getStatusCode().value()).isEqualTo(500);
        var line = accessLine("/api/orders").orElseThrow();
        assertThat(line.getMDCPropertyMap()).containsEntry("business_tx_id", "ORD-777001")
                .containsEntry("flow", "order").containsEntry("request_id", "req-t1");
        assertThat(logs.list).anySatisfy(e -> assertThat(e.getLevel().toString()).isEqualTo("ERROR"));
        assertThat(logs.list.stream().filter(e -> e.getLevel().toString().equals("ERROR")))
                .allSatisfy(e -> assertThat(e.getMDCPropertyMap()).containsEntry("business_tx_id", "ORD-777001"));
    }

    @Test
    void orderNumberIsDerivedWhenTheClientSendsNone() {
        var order = new OrderRequest("ada", "12 Market Street", "03/04/2026", List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(post("/api/orders", order).getStatusCode().value()).isEqualTo(201);
        assertThat(accessLine("/api/orders").orElseThrow().getMDCPropertyMap().get("business_tx_id")).startsWith("ORD-");
    }

    @Test
    void paymentCarriesTheOrderNumber() {
        post("/api/checkout", new CheckoutController.CheckoutRequest(1234, 12_000, 4));
        var line = accessLine("/api/checkout").orElseThrow();
        assertThat(line.getMDCPropertyMap()).containsEntry("business_tx_id", "ORD-1234").containsEntry("flow", "payment");
    }

    @Test
    void registrationCarriesAnApplicationNumberAndLoginNone() {
        post("/api/users", new UserController.RegisterRequest("ada", LocalDate.now().minusYears(35)));
        assertThat(accessLine("/api/users").orElseThrow().getMDCPropertyMap().get("business_tx_id")).startsWith("APP-");
        post("/api/login", new UserController.LoginRequest("ada"));
        assertThat(accessLine("/api/login").orElseThrow().getMDCPropertyMap()).doesNotContainKey("business_tx_id");
    }

    @Test
    void malformedHeaderIsIgnored() {
        http.get().uri("/api/products?page=0&size=5").header(BusinessTx.HEADER, "bad value\"{}").retrieve().toBodilessEntity();
        assertThat(accessLine("/api/products").orElseThrow().getMDCPropertyMap()).doesNotContainKey("business_tx_id");
    }

    @Test
    void sectorLabelSetsAreServed() {
        String body = get("/demo/api/sector-labels").getBody();
        assertThat(body).contains("\"insurance\"", "\"banking\"", "\"industry\"", "\"login\"", "\"payment\"", "\"order\"");
    }
}
