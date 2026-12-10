package com.buddy.api.commons.configurations.cache;

/** Toda chave no Redis começa com o nome da aplicação; o Redis é compartilhado. */
public final class CacheKeys {

    public static final String APP_PREFIX = "buddy-api:";
    public static final String RATE_LIMIT_COUNT_PREFIX = APP_PREFIX + "rate-limit:count:";

    private CacheKeys() {
    }
}
