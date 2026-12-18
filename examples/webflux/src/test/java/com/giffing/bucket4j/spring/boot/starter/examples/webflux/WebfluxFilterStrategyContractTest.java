package com.giffing.bucket4j.spring.boot.starter.examples.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.general.tests.filter.FilterStrategyContract;
import com.giffing.bucket4j.spring.boot.starter.webflux.DefaultWebfluxRateLimitFilter;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

class WebfluxFilterStrategyContractTest extends FilterStrategyContract {

    @Override
    protected int filter(RateLimitConditionMatchingStrategy strategy, List<Rule> rules) {
        var config = FilterStrategyContract.<ServerHttpRequest, ServerHttpResponse>configuration(
                strategy, rules, result -> new RateLimitResultWrapper(CompletableFuture.completedFuture(result)));
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/test").build());
        new DefaultWebfluxRateLimitFilter(config).filter(exchange, next -> {
            next.getResponse().setStatusCode(HttpStatus.NO_CONTENT);
            return next.getResponse().setComplete();
        }).block(Duration.ofSeconds(5));
        return exchange.getResponse().getStatusCode().value();
    }
}
