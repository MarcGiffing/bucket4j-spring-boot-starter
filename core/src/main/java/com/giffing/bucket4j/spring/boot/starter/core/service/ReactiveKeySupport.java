package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import reactor.core.publisher.Mono;

final class ReactiveKeySupport {

    private ReactiveKeySupport() {
    }

    static <R> Mono<String> key(ExpressionService expressions, String url, RateLimit rateLimit, ExpressionParams<R> params) {
        return Mono.defer(() -> {
            var value = expressions.parseValue(rateLimit.getCacheKey(), params);
            if (value instanceof Mono<?> mono) {
                return mono.map(expressions::convertToString);
            }
            return Mono.justOrEmpty(expressions.convertToString(value));
        }).defaultIfEmpty("null").map(value -> url + "-" + value);
    }
}
