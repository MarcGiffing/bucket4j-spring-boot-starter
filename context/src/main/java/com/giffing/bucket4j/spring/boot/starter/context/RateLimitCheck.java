package com.giffing.bucket4j.spring.boot.starter.context;


/**
 * Used to check if the rate limit should be performed independently of the servlet|webflux|gateway request filter
 */
@FunctionalInterface
public interface RateLimitCheck<R> {

    /**
     * @param params        parameter information
     * @param override optional request-specific expressions
     * @return null if no rate limit should be performed. (maybe skipped or shouldn't be executed).
     */
    RateLimitResultWrapper rateLimit(ExpressionParams<R> params, RateLimitOverride override);

}
