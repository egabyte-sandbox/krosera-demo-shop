package com.krosera.demoshop;

import java.io.IOException;
import java.net.ServerSocket;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

/** Boots the shop on a free port (traffic generator off) and gives tests a client that never throws on 4xx/5xx. */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {"demo.traffic.enabled=false", "demo.scenarios="})
public abstract class ShopHarness {

    private static final int PORT = freePort();

    protected final RestClient http = RestClient.builder()
            .baseUrl("http://127.0.0.1:" + PORT)
            .defaultStatusHandler(status -> true, (request, response) -> {
            })
            .build();

    @DynamicPropertySource
    static void ports(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> PORT);
    }

    protected ResponseEntity<String> get(String uri) {
        return http.get().uri(uri).retrieve().toEntity(String.class);
    }

    protected ResponseEntity<String> post(String uri, Object body) {
        return http.post().uri(uri).body(body).retrieve().toEntity(String.class);
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
