package com.cuzdan.notification.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Testlerde auth-service'in yerine geçen küçük HTTP sunucusu (JDK HttpServer). Yalnızca S5
 * ({@code GET /internal/users/active-ids}) taklit edilir; varsayılan yanıt boş liste. JVM başına bir kez açılır,
 * her testten sonra {@link #reset()}.
 */
public final class FakeAuthService {

    private static final FakeAuthService INSTANCE = new FakeAuthService();

    private final HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private volatile List<Long> activeIds = List.of();
    private volatile int failStatus;
    private volatile Map<String, String> lastHeaders = Map.of();

    private FakeAuthService() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/internal/users", this::handle);
        server.start();
    }

    public static FakeAuthService instance() {
        return INSTANCE;
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void activeIds(List<Long> ids) {
        this.activeIds = List.copyOf(ids);
    }

    /** Sonraki her isteğe bu durum koduyla yanıt verir. */
    public void failWith(int status) {
        this.failStatus = status;
    }

    public int hits() {
        return hits.get();
    }

    public Map<String, String> lastHeaders() {
        return lastHeaders;
    }

    public void reset() {
        hits.set(0);
        activeIds = List.of();
        failStatus = 0;
        lastHeaders = Map.of();
    }

    private void handle(HttpExchange exchange) throws IOException {
        hits.incrementAndGet();
        lastHeaders = exchange.getRequestHeaders().entrySet().stream()
                .collect(Collectors.toMap(e -> e.getKey().toLowerCase(), e -> e.getValue().getFirst()));
        if (failStatus != 0) {
            respond(exchange, failStatus, """
                    {"status":%d,"code":"INTERNAL_ERROR","message":"Beklenmeyen hata"}""".formatted(failStatus));
        } else if (exchange.getRequestURI().getPath().endsWith("/active-ids")) {
            respond(exchange, 200, activeIds.stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]")));
        } else {
            respond(exchange, 404, null);
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
        exchange.close();
    }
}
