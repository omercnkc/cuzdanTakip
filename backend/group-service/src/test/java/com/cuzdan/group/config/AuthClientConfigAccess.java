package com.cuzdan.group.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;

/** Birim testlerinin, üretimdeki paket içi kurucuları kullanabilmesi için köprü (test kaynaklarında). */
public final class AuthClientConfigAccess {

    private AuthClientConfigAccess() {
    }

    public static CircuitBreaker circuitBreaker(AuthClientProperties props) {
        return AuthClientConfig.circuitBreaker(props);
    }

    public static Retry retry(AuthClientProperties props) {
        return AuthClientConfig.retry(props);
    }
}
