package com.cuzdan.budget.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;

/** Birim testlerinin, üretimdeki paket içi kurucuları kullanabilmesi için köprü (test kaynaklarında). */
public final class GroupClientConfigAccess {

    private GroupClientConfigAccess() {
    }

    public static CircuitBreaker circuitBreaker(GroupClientProperties props) {
        return GroupClientConfig.circuitBreaker(props);
    }

    public static Retry retry(GroupClientProperties props) {
        return GroupClientConfig.retry(props);
    }
}
