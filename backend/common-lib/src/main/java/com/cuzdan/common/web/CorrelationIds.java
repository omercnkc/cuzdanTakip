package com.cuzdan.common.web;

import java.util.UUID;

/** Correlation id ile ilgili sabitler. Gateway üretir; servisler, Feign ve olaylar taşır. */
public final class CorrelationIds {

    public static final String HEADER = "X-Correlation-Id";
    /** Log deseninde %X{correlationId} olarak kullanılan MDC anahtarı. */
    public static final String MDC_KEY = "correlationId";
    /** Log deseninde %X{userId} olarak kullanılan MDC anahtarı. */
    public static final String MDC_USER_ID = "userId";

    private CorrelationIds() {
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
