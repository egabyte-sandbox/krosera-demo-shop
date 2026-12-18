package com.krosera.demoshop.control;

import com.krosera.demoshop.control.recon.ReconRuns;
import com.krosera.demoshop.control.recon.ShopOrders;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Demo controller and scenario panel (loopback only).
 * <pre>
 *   java -jar demo-control.jar                 serve the panel on 127.0.0.1:18451
 *   java -jar demo-control.jar generate 3      "Hata üret" for bug 3
 *   java -jar demo-control.jar stop 3 | reset | status
 * </pre>
 * The server also hosts the reconciliation demo ({@code /demo/runs}, EGMS-1502, see {@link ReconRuns}).
 */
public final class DemoControl {

    private static final Pattern BUG_PATH = Pattern.compile("^/api/scenarios/(\\d)/(generate|stop)$");

    private DemoControl() {
    }

    public static void main(String[] args) throws IOException {
        Settings settings = Settings.fromEnv(System.getenv());
        Operations operations = new Operations(settings);
        if (args.length > 0) {
            System.out.println(runCommand(operations, args));
            return;
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), settings.port()), 0);
        server.setExecutor(Executors.newFixedThreadPool(4));
        ReconRuns recon = new ReconRuns(ShopOrders.http(settings.shopUrl()), Clock.systemUTC(),
                Duration.ofSeconds(Long.parseLong(System.getenv().getOrDefault("DEMO_INVOICE_DUE_SECONDS", "300"))));
        server.createContext("/", exchange -> handle(operations, recon, exchange));
        server.start();
        System.out.println("demo-control on http://127.0.0.1:" + settings.port() + "/ repo=" + settings.repoDir());
    }

    static String runCommand(Operations operations, String[] args) {
        return switch (args[0]) {
            case "generate" -> operations.generate(Integer.parseInt(args[1]));
            case "stop" -> operations.stop(Integer.parseInt(args[1]));
            case "reset" -> operations.reset();
            case "status" -> operations.status();
            default -> throw new IllegalArgumentException("usage: generate <n> | stop <n> | reset | status");
        };
    }

    private static void handle(Operations operations, ReconRuns recon, HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        try {
            Optional<ReconRuns.Reply> reply = recon.handle(method, path, exchange.getRequestURI().getRawQuery());
            if (reply.isPresent()) {
                send(exchange, reply.get().status(), "application/json; charset=utf-8", reply.get().body());
            } else if (method.equals("GET") && path.equals("/")) {
                send(exchange, 200, "text/html; charset=utf-8", resource("/panel.html"));
            } else if (method.equals("GET") && path.equals("/api/status")) {
                send(exchange, 200, "application/json", operations.status());
            } else if (method.equals("POST") && path.equals("/api/reset")) {
                send(exchange, 200, "application/json", message(operations.reset()));
            } else if (method.equals("POST") && BUG_PATH.matcher(path).matches()) {
                Matcher matcher = BUG_PATH.matcher(path);
                matcher.matches();
                int bug = Integer.parseInt(matcher.group(1));
                String result = matcher.group(2).equals("generate") ? operations.generate(bug) : operations.stop(bug);
                send(exchange, 200, "application/json", message(result));
            } else {
                send(exchange, 404, "application/json", message("not found"));
            }
        } catch (RuntimeException e) {
            send(exchange, 500, "application/json", message(String.valueOf(e.getMessage())));
        }
    }

    private static String message(String text) {
        return "{\"message\":" + Operations.json(text) + "}";
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = DemoControl.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void send(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
