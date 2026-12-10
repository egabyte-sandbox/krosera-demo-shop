package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.krosera.demoshop.inventory.StockController;
import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.payment.CheckoutController;
import com.krosera.demoshop.user.UserController;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ordinary traffic must work on the baseline: only the scenario inputs break it. */
class NormalFlowsTest extends ShopHarness {

    @Test
    void listsFullPages() {
        assertThat(get("/api/products?page=0&size=15").getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(get("/api/products?page=2&size=15").getStatusCode().is2xxSuccessful()).isTrue();
    }

    @Test
    void listsLastPartialPage() {
        assertThat(get("/api/products?page=4&size=10").getStatusCode().is2xxSuccessful()).isTrue();
    }

    @Test
    void searchesCatalog() {
        assertThat(get("/api/products/search?q=lamp").getStatusCode().is2xxSuccessful()).isTrue();
    }

    @Test
    void createsOrder() {
        OrderRequest order = new OrderRequest("ada", "12 Market Street", "03/04/2026",
                List.of(new OrderRequest.Item("SKU-001", 1)));
        assertThat(post("/api/orders", order).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void rejectsOrderWithoutAddress() {
        OrderRequest order = new OrderRequest("ada", null, "03/04/2026",
                List.of(new OrderRequest.Item("SKU-001", 1)));
        var response = post("/api/orders", order);
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).contains("shipping address is required");
    }

    @Test
    void registersAdultAndLogsIn() {
        var register = new UserController.RegisterRequest("ada", LocalDate.now().minusYears(35));
        assertThat(post("/api/users", register).getStatusCode().value()).isEqualTo(201);
        assertThat(post("/api/login", new UserController.LoginRequest("ada")).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void paysInInstallments() {
        var checkout = new CheckoutController.CheckoutRequest(1001, 12_000, 4);
        assertThat(post("/api/checkout", checkout).getBody()).contains("3000");
    }

    @Test
    void rejectsZeroInstallments() {
        var checkout = new CheckoutController.CheckoutRequest(1002, 24_900, 0);
        var response = post("/api/checkout", checkout);
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).contains("installments must be at least 1");
    }

    @Test
    void reservesStock() {
        var reserve = new StockController.ReserveRequest("SKU-010", 1);
        assertThat(post("/api/stock/reserve", reserve).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void healthIsUp() {
        assertThat(get("/actuator/health").getBody()).contains("UP");
    }
}
