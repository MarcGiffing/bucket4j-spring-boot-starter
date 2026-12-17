package com.giffing.bucket4j.spring.boot.starter.context;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Holds exactly one synchronous or asynchronous rate-limit result.
 */
public final class RateLimitResultWrapper {

    private final RateLimitResult rateLimitResult;

    private final CompletableFuture<RateLimitResult> rateLimitResultCompletableFuture;

    public RateLimitResultWrapper(RateLimitResult rateLimitResult) {
        this.rateLimitResult = Objects.requireNonNull(rateLimitResult, "rateLimitResult");
        this.rateLimitResultCompletableFuture = null;
    }

    public RateLimitResultWrapper(CompletableFuture<RateLimitResult> rateLimitResultCompletableFuture) {
        this.rateLimitResult = null;
        this.rateLimitResultCompletableFuture = Objects.requireNonNull(rateLimitResultCompletableFuture, "rateLimitResultCompletableFuture");
    }

    public boolean isSynchronous() {
        return rateLimitResult != null;
    }

    public RateLimitResult getRateLimitResult() {
        if (rateLimitResult == null) {
            throw new IllegalStateException("Expected a synchronous rate-limit result but received an asynchronous result");
        }
        return rateLimitResult;
    }

    public CompletableFuture<RateLimitResult> getRateLimitResultCompletableFuture() {
        if (rateLimitResultCompletableFuture == null) {
            throw new IllegalStateException("Expected an asynchronous rate-limit result but received a synchronous result");
        }
        return rateLimitResultCompletableFuture;
    }
}
