package com.cuzdan.notification.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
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
 * Testlerde auth-service'in yerine geçen küçük HTTP sunucusu (JDK HttpServer). S5
 * ({@code GET /internal/users/active-ids}, varsayılan boş liste) ve S4 ({@code GET /internal/users/{id}/contact},
 * varsayılan kullanici{id}@example.com / Ad{id}) taklit edilir. JVM başına bir kez açılır, her testten sonra
 * {@link #reset()}.
 */
public final class FakeAuthService {

    private static final FakeAuthService INSTANCE = new FakeAuthService();
    private static final Pattern CONTACT = Pattern.compile(".*/internal/users/(\\d+)/contact");

    private final HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final AtomicInteger contactHits = new AtomicInteger();
    private final Set<Long> unknownIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> contactIds = ConcurrentHashMap.newKeySet();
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

    /** S5 (active-ids) istek sayısı. */
    public int hits() {
        return hits.get();
    }

    /** S4 (contact) istek sayısı. */
    public int contactHits() {
        return contactHits.get();
    }

    /** S4 ile adresi sorulan kullanıcılar. */
    public Set<Long> contactIds() {
        return Set.copyOf(contactIds);
    }

    /** S4 bu kullanıcı için 404 döner. */
    public void unknown(long userId) {
        unknownIds.add(userId);
    }

    public Map<String, String> lastHeaders() {
        return lastHeaders;
    }

    public void reset() {
        hits.set(0);
        contactHits.set(0);
        unknownIds.clear();
        contactIds.clear();
        activeIds = List.of();
        failStatus = 0;
        lastHeaders = Map.of();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        Matcher contact = CONTACT.matcher(path);
        if (contact.matches()) {
            contactHits.incrementAndGet();
        } else {
            hits.incrementAndGet();
            // Başlıklar yalnızca S5 için tutulur: arka planda süren bir S4 isteği S5 kontrolünü bozmasın
            lastHeaders = exchange.getRequestHeaders().entrySet().stream()
                    .collect(Collectors.toMap(e -> e.getKey().toLowerCase(), e -> e.getValue().getFirst()));
        }
        if (failStatus != 0) {
            respond(exchange, failStatus, """
                    {"status":%d,"code":"INTERNAL_ERROR","message":"Beklenmeyen hata"}""".formatted(failStatus));
        } else if (path.endsWith("/active-ids")) {
            respond(exchange, 200, activeIds.stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]")));
        } else if (contact.matches()) {
            long id = Long.parseLong(contact.group(1));
            contactIds.add(id);
            if (unknownIds.contains(id)) {
                respond(exchange, 404, """
                        {"status":404,"code":"RESOURCE_NOT_FOUND","message":"Kullanıcı bulunamadı"}""");
            } else {
                respond(exchange, 200, """
                        {"email":"kullanici%d@example.com","firstName":"Ad%d"}""".formatted(id, id));
            }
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
