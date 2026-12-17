package com.giffing.bucket4j.spring.boot.starter.context;

import lombok.Builder;

/**
 * Request-specific expressions. Null or empty values retain the configured expression.
 */
@Builder
public record RateLimitOverride(String cacheKey, String executeCondition, String skipCondition) {
}
