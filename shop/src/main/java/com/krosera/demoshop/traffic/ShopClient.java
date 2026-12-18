package com.krosera.demoshop.traffic;

import com.krosera.demoshop.inventory.StockController;
import com.krosera.demoshop.logging.BusinessTx;
import com.krosera.demoshop.order.OrderRequest;
import com.krosera.demoshop.order.RefundRequest;
import com.krosera.demoshop.payment.CheckoutController;
import com.krosera.demoshop.user.UserController;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.web.client.RestClient;

/** The synthetic "storefront": calls the order service over HTTP, the way a real client would. */
class ShopClient {

    private final RestClient http;

    ShopClient(String baseUrl) {
        this.http = RestClient.builder().baseUrl(baseUrl).build();
    }

    void listProducts(int page, int size) {
        call(http.get().uri("/api/products?page={p}&size={s}", page, size));
    }

    void search(String term) {
        call(http.get().uri("/api/products/search?q={q}", term));
    }

    void login(String name) {
        call(http.post().uri("/api/login").body(new UserController.LoginRequest(name)));
    }

    void register(String txId, String name, LocalDate birthDate) {
        call(http.post().uri("/api/users").header(BusinessTx.HEADER, txId)
                .body(new UserController.RegisterRequest(name, birthDate)));
    }

    void order(String txId, String address, String deliveryDate, String sku) {
        OrderRequest request = new OrderRequest("customer-" + sku, address, deliveryDate,
                List.of(new OrderRequest.Item(sku, 1)));
        call(http.post().uri("/api/orders").header(BusinessTx.HEADER, txId).body(request));
    }

    void checkout(long orderId, int amountCents, int installments) {
        call(http.post().uri("/api/checkout").header(BusinessTx.HEADER, BusinessTx.orderNo(orderId))
                .body(new CheckoutController.CheckoutRequest(orderId, amountCents, installments)));
    }

    void refund(long orderId, String refundId, String type, String amount, int installments) {
        call(http.post().uri("/api/orders/{id}/refund", orderId).header(BusinessTx.HEADER, BusinessTx.orderNo(orderId))
                .body(new RefundRequest(refundId, type, amount, installments)));
    }

    void reserve(String sku, int qty) {
        call(http.post().uri("/api/stock/reserve").body(new StockController.ReserveRequest(sku, qty)));
    }

    void restock(String sku, int qty) {
        call(http.post().uri("/api/stock/{sku}/restock", sku).body(new StockController.RestockRequest(qty)));
    }

    /** Failures are the point of some scenarios; the server already logged them, the client stays silent. */
    private static void call(RestClient.RequestHeadersSpec<?> request) {
        try {
            request.header("X-Request-Id", "gen-" + UUID.randomUUID().toString().substring(0, 8)).retrieve().toBodilessEntity();
        } catch (RuntimeException ignored) {
            // intentionally ignored
        }
    }
}
