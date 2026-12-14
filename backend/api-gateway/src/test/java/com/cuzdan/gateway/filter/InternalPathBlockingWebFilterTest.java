package com.cuzdan.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.exception.ResourceNotFoundException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/**
 * /internal/** dışarıdan hiçbir yazımla erişilememeli (plan §6.2). Yollar URI.create ile verilir:
 * MockServerHttpRequest.get(String) şablonu %'yi yeniden kodlar ve atlatma denemesini bozardı.
 */
class InternalPathBlockingWebFilterTest {

    private final InternalPathBlockingWebFilter filter = new InternalPathBlockingWebFilter();
    private final AtomicBoolean forwarded = new AtomicBoolean();
    private final WebFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    private Mono<Void> run(String rawPath) {
        var request = MockServerHttpRequest.method(HttpMethod.GET, URI.create("http://localhost" + rawPath)).build();
        return filter.filter(MockServerWebExchange.from(request), chain);
    }

    @ParameterizedTest(name = "{0} engellenir")
    @ValueSource(strings = {
            "/internal",
            "/internal/",
            "/internal/users/batch",
            "/INTERNAL/users",                   // büyük/küçük harf
            "/Internal/stats",
            "/%69nternal/users",                 // %69 = i
            "/%49NTERNAL/users",                 // %49 = I
            "/internal%2Fusers",                 // kodlanmış eğik çizgi
            "//internal/users",                  // çift eğik çizgi
            "/%2Finternal/users",
            "/api/auth/../../internal/users",    // nokta segmentleri: arka servis normalleştirir
            "/api/auth/%2e%2e/%2e%2e/internal/users",
            "/./internal/users",
            "/api/../../../internal/users",      // kökün üstüne çıkma denemesi
    })
    void blocksInternalPathsWith404(String path) {
        StepVerifier.create(run(path))
                .expectError(ResourceNotFoundException.class)
                .verify();
        assertThat(forwarded).as("zincire iletilmemeli").isFalse();
    }

    @ParameterizedTest(name = "{0} geçer")
    @ValueSource(strings = {
            "/api/auth/login",
            "/api/groups/5/expenses",
            "/internalx",                        // yalnızca önek benzerliği
            "/api/notes/internal-memo",
            "/api/docs",
            "/api/groups/../groups/5",           // nokta segmenti ama hedef /internal değil
    })
    void passesOtherPaths(String path) {
        StepVerifier.create(run(path)).verifyComplete();
        assertThat(forwarded).isTrue();
    }
}
