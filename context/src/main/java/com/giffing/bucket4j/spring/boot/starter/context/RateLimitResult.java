package com.giffing.bucket4j.spring.boot.starter.context;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * This data class holds the information of a rate limit check.
 */
@Data
@Builder(toBuilder = true)
public class RateLimitResult {

    /**
     * If the request was only for estimation without consuming any tokens.
     */
    private final boolean estimation;

    /**
     * The tokens that are consumed.
     * <p>
     * If {@link #estimation} is true no tokens are consumed.
     */
    private final boolean consumed;

    /**
     * The number of tokens that remains until rate limit is executed.
     */
    private final long remainingTokens;

    /**
     * The time in nanoseconds until the next tokens will be refilled.
     */
    private final long nanosToWaitForRefill;

    /**
     * The time in nanoseconds until the tokens are refilled to its maximum.
     */
    private final long nanosToWaitForReset;

    /**
     * True if the rate limit could not be applied (e.g. cache error with {@link CacheErrorStrategy#ALLOW}).
     * A skipped result must be ignored like a skipped rate limit check.
     */
    private final boolean skipped;

    /**
     * The quota policies of the bandwidths of the rate limit (used for the IETF RateLimit headers).
     */
    @Builder.Default
    private final List<RateLimitPolicy> policies = List.of();

    public static RateLimitResult skippedResult() {
        return RateLimitResult.builder().consumed(true).skipped(true).build();
    }

    public static RateLimitResult rejectedResult() {
        return RateLimitResult.builder().consumed(false).build();
    }
}
