package com.cuzdan.auth.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Testlerde group-service'in yerine geçen küçük HTTP sunucusu (JDK'nın HttpServer'ı; ek kütüphane yok).
 * /internal/groups/users/{id}/balance-summary ucunu taklit eder. Varsayılan yanıt sıfır borç, sıfır alacak,
 * sıfır grup; testler kullanıcıya özel özet, hata ve gecikme kurabilir. JVM başına bir kez açılır; her testten
 * sonra {@link #reset()}.
 */
public final class FakeGroupService {

    private static final Pattern PATH = Pattern.compile("/internal/groups/users/(\\d+)/balance-summary");
    private static final FakeGroupService INSTANCE = new FakeGroupService();

    private final HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final Map<Long, String> summaries = new ConcurrentHashMap<>();
    private volatile Map<String, String> lastHeaders = Map.of();
    private volatile int failStatus;
    private volatile String failBody;
    private volatile Duration delay = Duration.ZERO;

    private FakeGroupService() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/internal/groups", this::handle);
        server.start();
    }

    public static FakeGroupService instance() {
        return INSTANCE;
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void summary(long userId, String totalOwed, String totalReceivable, int groupCount) {
        summaries.put(userId, """
                {"totalOwed":%s,"totalReceivable":%s,"groupCount":%d}"""
                .formatted(totalOwed, totalReceivable, groupCount));
    }

    /** Sonraki her isteğe bu durum koduyla, gövdesiz yanıt verir. */
    public void failWith(int status) {
        failWith(status, null);
    }

    /** Sonraki her isteğe bu durum kodu ve gövdeyle (ör. standart ErrorResponse JSON'ı) yanıt verir. */
    public void failWith(int status, String body) {
        this.failStatus = status;
        this.failBody = body;
    }

    public void delay(Duration delay) {
        this.delay = delay;
    }

    public int hits() {
        return hits.get();
    }

    public Map<String, String> lastHeaders() {
        return lastHeaders;
    }

    public void reset() {
        hits.set(0);
        summaries.clear();
        lastHeaders = Map.of();
        failStatus = 0;
        failBody = null;
        delay = Duration.ZERO;
    }

    private void handle(HttpExchange exchange) throws IOException {
        hits.incrementAndGet();
        lastHeaders = exchange.getRequestHeaders().entrySet().stream()
                .collect(Collectors.toMap(e -> e.getKey().toLowerCase(), e -> e.getValue().getFirst()));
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
        Matcher m = PATH.matcher(exchange.getRequestURI().getPath());
        if (!m.matches()) {
            respond(exchange, 404, null);
            return;
        }
        respond(exchange, 200, summaries.getOrDefault(Long.parseLong(m.group(1)),
                "{\"totalOwed\":0.00,\"totalReceivable\":0.00,\"groupCount\":0}"));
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
