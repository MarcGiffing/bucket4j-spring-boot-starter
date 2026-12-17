package com.giffing.bucket4j.spring.boot.starter.context;


/**
 * Used to check if the rate limit should be performed independently from the servlet|webflux|gateway request filter
 */
@FunctionalInterface
public interface PostRateLimitCheck<R, P> {

    /**
     * @param params the request information and expression variables
     * @param response the response information object
     * @param override optional request-specific expressions, matching the pre-check
     * @return null if no rate limit should be performed. (maybe skipped or shouldn't be executed).
     */
    RateLimitResultWrapper rateLimit(ExpressionParams<R> params, P response, RateLimitOverride override);

    default RateLimitResultWrapper rateLimit(R request, P response) {
        return rateLimit(new ExpressionParams<>(request), response, null);
    }

}
