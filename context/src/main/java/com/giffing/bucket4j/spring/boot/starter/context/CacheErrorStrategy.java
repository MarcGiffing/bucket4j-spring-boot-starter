package com.giffing.bucket4j.spring.boot.starter.context;

/**
 * Defines how a rate limit check behaves if the cache (e.g. Redis) is not available or responds with an error.
 */
public enum CacheErrorStrategy {

    /**
     * The exception of the cache is propagated (default).
     */
    THROW,

    /**
     * The rate limit is not applied and the request is allowed.
     */
    ALLOW,

    /**
     * The request is rejected as if the rate limit has been exceeded.
     */
    DENY,

}
