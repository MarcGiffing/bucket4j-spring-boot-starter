package com.giffing.bucket4j.spring.boot.starter.context;

/**
 * Controls when Servlet and WebFlux filters stop checking rate limits before handling a request.
 */
public enum RateLimitConditionMatchingStrategy {

    /**
     * Check matching limits in configuration order and stop at the first rejection.
     */
    ALL,
    /**
     * Check only the first matching limit, even if it rejects the request.
     */
    FIRST,

}
