package com.giffing.bucket4j.spring.boot.starter.context;

/**
 * Customizes a rejected response before it is written. The request is an
 * HttpServletRequest for servlet filters and a ServerHttpRequest for WebFlux.
 */
@FunctionalInterface
public interface RateLimitResponseCustomizer {

    void customize(Object request, RateLimitResult result, RateLimitResponse response);
}
