package com.giffing.bucket4j.spring.boot.starter.context;

/**
 * Defines which rate limit HTTP response headers are returned by the servlet and webflux filters.
 */
public enum RateLimitHeaderStyle {

    /**
     * The starter specific headers X-Rate-Limit-Remaining and X-Rate-Limit-Retry-After-Seconds
     * and the standard Retry-After header if the request is rejected (default).
     */
    LEGACY,

    /**
     * The IETF RateLimit and RateLimit-Policy headers (draft-ietf-httpapi-ratelimit-headers-12)
     * and the standard Retry-After header if the request is rejected.
     */
    IETF,

    /**
     * The headers of {@link #LEGACY} and {@link #IETF}.
     */
    BOTH,

    /**
     * No rate limit headers.
     */
    NONE,

}
