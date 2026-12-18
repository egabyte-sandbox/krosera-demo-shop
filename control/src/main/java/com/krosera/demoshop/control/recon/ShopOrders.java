package com.krosera.demoshop.control.recon;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** The shop's order endpoint as the driver sees it: {@code POST /api/orders} with the business transaction header. */
public interface ShopOrders {

    String TX_HEADER = "X-Business-Tx-Id";

    Response post(String txId, String jsonBody) throws IOException;

    record Response(int status, String body) {
    }

    static ShopOrders http(String shopUrl) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        return (txId, jsonBody) -> {
            HttpRequest request = HttpRequest.newBuilder(URI.create(shopUrl + "/api/orders"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header(TX_HEADER, txId)
                    .header("X-Request-Id", "recon-" + txId)
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                return new Response(response.statusCode(), response.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            }
        };
    }
}
