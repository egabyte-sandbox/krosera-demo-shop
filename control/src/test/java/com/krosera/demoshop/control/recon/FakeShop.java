package com.krosera.demoshop.control.recon;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Answers {@code POST /api/orders} the way the shop's {@code OrderController} does (HTTP 201, the order echoed with
 * a new id, the delivery date as ISO date). The contract itself is pinned on the shop side by
 * {@code OrderResponseContractTest}. The first request whose transaction id ends with a suffix in {@link #failOnce} answers 503.
 */
final class FakeShop implements AutoCloseable {

    record Received(String txId, String body) {
    }

    final List<Received> received = new ArrayList<>();
    final Set<String> failOnce = ConcurrentHashMap.newKeySet();
    volatile Consumer<String> onRequest = tx -> {
    };
    private final AtomicLong ids = new AtomicLong(1000);
    private final HttpServer server;

    FakeShop() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/api/orders", exchange -> {
            String txId = exchange.getRequestHeaders().getFirst(ShopOrders.TX_HEADER);
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (received) {
                received.add(new Received(txId, body));
            }
            onRequest.accept(txId);
            int status;
            String answer;
            if (failOnce.removeIf(txId::endsWith)) {
                status = 503;
                answer = "{\"error\":\"unavailable\"}";
            } else {
                Map<String, Object> request = Json.object(Json.parse(body));
                Map<String, Object> order = new LinkedHashMap<>();
                order.put("id", ids.incrementAndGet());
                order.put("customer", request.get("customer"));
                order.put("address", String.valueOf(request.get("address")).toUpperCase());
                order.put("deliveryDate", LocalDate.parse((String) request.get("deliveryDate"),
                        DateTimeFormatter.ofPattern("MM/dd/yyyy")).toString());
                order.put("items", request.get("items"));
                status = 201;
                answer = Json.write(order);
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    List<Received> received() {
        synchronized (received) {
            return List.copyOf(received);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
