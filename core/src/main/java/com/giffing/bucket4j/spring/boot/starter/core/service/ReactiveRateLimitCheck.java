package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import reactor.core.publisher.Mono;

public interface ReactiveRateLimitCheck<R> extends RateLimitCheck<R> {
    Mono<RateLimitResultWrapper> rateLimitReactive(ExpressionParams<R> params, RateLimitOverride override);
}
