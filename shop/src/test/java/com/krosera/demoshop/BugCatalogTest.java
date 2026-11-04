package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.inventory.StockController;
import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.payment.CheckoutController;
import com.krosera.demoshop.user.UserController;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * REQ-DMO-001: each of the eight bugs shows up as the cataloged exception when its trigger input arrives.
 * These tests describe the baseline (buggy) code, so they run only with {@code -Pcatalog}; a fix PR does not touch them.
 */
@Tag("catalog")
@ExtendWith(OutputCaptureExtension.class)
class BugCatalogTest extends ShopHarness {

    private static final String GOOD_ADDRESS = "12 Market Street";

    @Test
    void bug1_emptyAddress(CapturedOutput out) {
        var order = new OrderRequest("ada", null, "05/11/2026", List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(post("/api/orders", order).getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("java.lang.NullPointerException");
    }

    @Test
    void bug2_dateFormat(CapturedOutput out) {
        var order = new OrderRequest("ada", GOOD_ADDRESS, "25/12/2026", List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(post("/api/orders", order).getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("java.time.format.DateTimeParseException");
    }

    @Test
    void bug3_lastPageLosesRecord(CapturedOutput out) {
        assertThat(get("/api/products?page=4&size=10").getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("ResultCountMismatchException");
    }

    @Test
    void bug4_cacheDisabledByWrongKey(CapturedOutput out) {
        List<CompletableFuture<Integer>> calls = IntStream.range(0, 40)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> get("/api/products/search?q=mug").getStatusCode().value()))
                .toList();
        assertThat(calls.stream().map(CompletableFuture::join)).contains(500);
        assertThat(out).contains("CatalogStoreOverloadException");
    }

    @Test
    void bug5_stockRace(CapturedOutput out) {
        post("/api/stock/SKU-LTD/restock", new StockController.RestockRequest(5));
        List<CompletableFuture<Integer>> calls = IntStream.range(0, 8)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> post("/api/stock/reserve",
                        new StockController.ReserveRequest("SKU-LTD", 1)).getStatusCode().value()))
                .toList();
        assertThat(calls.stream().map(CompletableFuture::join)).contains(500);
        assertThat(out).contains("OversoldException");
    }

    @Test
    void bug6_providerTimeout(CapturedOutput out) {
        http.put().uri("/demo/api/scenarios/6?active=true").retrieve().toBodilessEntity();
        try {
            boolean timedOut = IntStream.range(0, 30)
                    .mapToObj(i -> post("/api/checkout", new CheckoutController.CheckoutRequest(1, 9_900, 3)))
                    .anyMatch(r -> r.getStatusCode().value() == 504);
            assertThat(timedOut).isTrue();
            assertThat(out).contains("PaymentProviderTimeoutException");
        } finally {
            http.put().uri("/demo/api/scenarios/6?active=false").retrieve().toBodilessEntity();
        }
    }

    @Test
    void bug7_ageAbove100(CapturedOutput out) {
        var register = new UserController.RegisterRequest("senior", LocalDate.now().minusYears(104));
        assertThat(post("/api/users", register).getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("BusinessRuleViolationException");
    }

    @Test
    void bug8_zeroInstallments(CapturedOutput out) {
        var checkout = new CheckoutController.CheckoutRequest(1, 24_900, 0);
        assertThat(post("/api/checkout", checkout).getStatusCode().value()).isEqualTo(500);
        assertThat(out).contains("java.lang.ArithmeticException");
    }
}
