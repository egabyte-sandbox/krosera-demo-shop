package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.inventory.StockController;
import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.payment.CheckoutController;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** EGMS-710: error records name their entry point (HTTP route template or message destination). */
class EntryPointFieldsTest extends ShopHarness {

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

    private List<Map<String, String>> errors() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.ERROR).map(ILoggingEvent::getMDCPropertyMap).toList();
    }

    @Test
    void errorOfARequestCarriesMethodAndRoute() {
        post("/api/orders", new OrderRequest("ada", "12 Market Street", "not-a-date", List.of(new OrderRequest.Item("SKU-001", 1))));
        assertThat(errors()).singleElement().satisfies(mdc -> assertThat(mdc)
                .containsEntry("http_request_method", "POST").containsEntry("http_route", "/api/orders")
                .doesNotContainKey("messaging_system"));
    }

    @Test
    void routeIsTheTemplateNotTheUrl() {
        post("/api/stock/SKU-001/restock", new StockController.RestockRequest(500));
        assertThat(logs.list).anySatisfy(e -> assertThat(e.getMDCPropertyMap())
                .containsEntry("http_route", "/api/stock/{sku}/restock"));
    }

    @Test
    void errorOfTheReceiptListenerCarriesItsDestination() throws InterruptedException {
        http.put().uri("/demo/api/scenarios/6?active=true").retrieve().toBodilessEntity();
        try {
            IntStream.range(0, 20).forEach(i -> post("/api/checkout", new CheckoutController.CheckoutRequest(7_000 + i, 9_900, 3)));
            long end = System.currentTimeMillis() + 40_000;
            while (listenerErrors().isEmpty() && System.currentTimeMillis() < end) {
                Thread.sleep(200);
            }
        } finally {
            http.put().uri("/demo/api/scenarios/6?active=false").retrieve().toBodilessEntity();
        }
        assertThat(listenerErrors()).isNotEmpty().allSatisfy(e -> assertThat(e.getMDCPropertyMap())
                .containsEntry("messaging_system", "in-memory")
                .containsEntry("messaging_destination_name", "payment-receipts")
                .containsEntry("flow", "payment")
                .containsKey("business_tx_id")
                .doesNotContainKey("http_route"));
    }

    private List<ILoggingEvent> listenerErrors() {
        return logs.list.stream()
                .filter(e -> e.getLevel() == Level.ERROR && e.getLoggerName().endsWith("PaymentReceiptListener")).toList();
    }
}
