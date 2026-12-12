package com.cuzdan.group.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Testlerde auth-service'in yerine geçen küçük HTTP sunucusu (JDK'nın kendi HttpServer'ı; ek kütüphane yok).
 * /internal/users/batch ve /by-email uçlarını taklit eder. Varsayılan: her id için "Ad{id} Soyad{id}",
 * e-posta kullanici{id}@example.com. Testler hata, gecikme ve "kayıtsız kullanıcı" durumları kurabilir.
 * JVM başına bir kez açılır; her testten sonra {@link #reset()}.
 */
public final class FakeAuthService {

    private static final Pattern EMAIL = Pattern.compile("kullanici(\\d+)@example\\.com");
    private static final FakeAuthService INSTANCE = new FakeAuthService();

    private final HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final Set<Long> unknownIds = ConcurrentHashMap.newKeySet();
    private final List<Map<String, String>> requestHeaders = new ArrayList<>();
    private volatile int failStatus;
    private volatile String failBody;
    private volatile Duration delay = Duration.ZERO;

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

    /** Sonraki her isteğe bu durum koduyla yanıt verir; body null ise gövdesiz. */
    public void failWith(int status, String body) {
        this.failStatus = status;
        this.failBody = body;
    }

    public void delay(Duration delay) {
        this.delay = delay;
    }

    public void unknown(long userId) {
        unknownIds.add(userId);
    }

    public int hits() {
        return hits.get();
    }

    public synchronized Map<String, String> lastHeaders() {
        return requestHeaders.isEmpty() ? Map.of() : requestHeaders.getLast();
    }

    public synchronized void reset() {
        hits.set(0);
        unknownIds.clear();
        requestHeaders.clear();
        failStatus = 0;
        failBody = null;
        delay = Duration.ZERO;
    }

    private void handle(HttpExchange exchange) throws IOException {
        hits.incrementAndGet();
        synchronized (this) {
            requestHeaders.add(exchange.getRequestHeaders().entrySet().stream()
                    .collect(Collectors.toMap(e -> e.getKey().toLowerCase(), e -> e.getValue().getFirst())));
        }
        try {
            if (!delay.isZero()) {
                Thread.sleep(delay.toMillis());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (failStatus != 0) {
            respond(exchange, failStatus, failBody);
            return;
        }
        String path = exchange.getRequestURI().getPath();
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
        if (path.endsWith("/batch")) {
            String users = Arrays.stream(query.get("ids").split(","))
                    .map(Long::parseLong)
                    .filter(id -> !unknownIds.contains(id))
                    .map(FakeAuthService::userJson)
                    .collect(Collectors.joining(",", "[", "]"));
            respond(exchange, 200, users);
        } else if (path.endsWith("/by-email")) {
            Matcher m = EMAIL.matcher(query.getOrDefault("email", ""));
            if (m.matches() && !unknownIds.contains(Long.parseLong(m.group(1)))) {
                respond(exchange, 200, userJson(Long.parseLong(m.group(1))));
            } else {
                respond(exchange, 404, """
                        {"status":404,"code":"RESOURCE_NOT_FOUND","message":"Kullanıcı bulunamadı"}""");
            }
        } else {
            respond(exchange, 404, null);
        }
    }

    private static String userJson(long id) {
        return """
                {"id":%d,"firstName":"Ad%d","lastName":"Soyad%d","email":"kullanici%d@example.com","status":"ACTIVE"}"""
                .formatted(id, id, id, id);
    }

    private static Map<String, String> query(String raw) {
        if (raw == null) {
            return Map.of();
        }
        return Arrays.stream(raw.split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(p -> p[0], p -> URLDecoder.decode(p.length > 1 ? p[1] : "",
                        StandardCharsets.UTF_8), (a, b) -> a + "," + b));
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
