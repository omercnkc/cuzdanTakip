package com.cuzdan.common.web;

import java.util.UUID;
import java.util.regex.Pattern;

/** Correlation id ile ilgili sabitler. Gateway üretir; servisler, Feign ve olaylar taşır. */
public final class CorrelationIds {

    public static final String HEADER = "X-Correlation-Id";
    /** Log deseninde %X{correlationId} olarak kullanılan MDC anahtarı. */
    public static final String MDC_KEY = "correlationId";
    /** Log deseninde %X{userId} olarak kullanılan MDC anahtarı. */
    public static final String MDC_USER_ID = "userId";

    /** Log enjeksiyonunu önlemek için dışarıdan gelen id'de yalnızca makul karakterler kabul edilir. */
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    private CorrelationIds() {
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    /** Dışarıdan (HTTP başlığı, mesaj başlığı) gelen id güvenliyse onu, değilse yeni bir id döner. */
    public static String sanitizeOrNew(String incoming) {
        return incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : newId();
    }
}
