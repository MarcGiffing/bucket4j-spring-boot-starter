package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.PostRateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import reactor.core.publisher.Mono;

public interface ReactivePostRateLimitCheck<R, P> extends PostRateLimitCheck<R, P> {
    Mono<RateLimitResultWrapper> rateLimitReactive(ExpressionParams<R> params, P response, RateLimitOverride override);
}
