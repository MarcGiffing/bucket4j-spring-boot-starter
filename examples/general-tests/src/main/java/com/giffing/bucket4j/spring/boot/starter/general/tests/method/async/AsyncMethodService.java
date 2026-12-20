package com.giffing.bucket4j.spring.boot.starter.general.tests.method.async;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class AsyncMethodService {

    private final AtomicInteger futureInvocations = new AtomicInteger();
    private final AtomicInteger rejectedFutureInvocations = new AtomicInteger();
    private final AtomicInteger monoInvocations = new AtomicInteger();
    private final AtomicInteger fluxInvocations = new AtomicInteger();

    @RateLimiting(name = "future", fallbackMethodName = "futureFallback")
    public CompletableFuture<String> future(String value) {
        futureInvocations.incrementAndGet();
        return CompletableFuture.completedFuture("future:" + value);
    }

    public CompletableFuture<String> futureFallback(String value) {
        return CompletableFuture.completedFuture("future-fallback:" + value);
    }

    @RateLimiting(name = "future-rejected")
    public CompletableFuture<String> futureRejected(String value) {
        rejectedFutureInvocations.incrementAndGet();
        return CompletableFuture.completedFuture("future-rejected:" + value);
    }

    @RateLimiting(name = "mono", fallbackMethodName = "monoFallback")
    public Mono<String> mono(String value) {
        monoInvocations.incrementAndGet();
        return Mono.just("mono:" + value);
    }

    public Mono<String> monoFallback(String value) {
        return Mono.just("mono-fallback:" + value);
    }

    @RateLimiting(name = "flux-post")
    public Flux<String> fluxPost() {
        fluxInvocations.incrementAndGet();
        return Flux.just("skip", "consume", "consume");
    }

    public int getFutureInvocations() {
        return futureInvocations.get();
    }

    public int getRejectedFutureInvocations() {
        return rejectedFutureInvocations.get();
    }

    public int getMonoInvocations() {
        return monoInvocations.get();
    }

    public int getFluxInvocations() {
        return fluxInvocations.get();
    }
}
