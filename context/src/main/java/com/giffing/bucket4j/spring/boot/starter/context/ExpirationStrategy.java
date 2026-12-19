package com.giffing.bucket4j.spring.boot.starter.context;

/**
 * Defines when an unused bucket is removed from the distributed cache.
 */
public enum ExpirationStrategy {

    /**
     * Keeps the behaviour of the cache implementation (e.g. Redis removes buckets 10 seconds
     * after they are fully refilled, all other caches don't expire buckets).
     */
    DEFAULT,

    /**
     * Removes a bucket when it is fully refilled plus the configured duration.
     */
    REFILL_UP_TO_MAX,

    /**
     * Removes a bucket after the configured duration since the last write.
     */
    FIXED_TTL,

    /**
     * Buckets never expire.
     */
    NONE,

}
