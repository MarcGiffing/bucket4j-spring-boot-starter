package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.header.RateLimitHeaders;
import com.giffing.bucket4j.spring.boot.starter.core.service.ReactivePostRateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.core.service.ReactiveRateLimitCheck;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;

@Data
@Slf4j
public class AbstractReactiveFilter {

    private FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig;

    public AbstractReactiveFilter(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig) {
        this.filterConfig = filterConfig;
    }

    protected boolean urlMatches(ServerHttpRequest request) {
        return request.getURI().getPath().matches(filterConfig.getUrl());
    }

    protected Mono<Void> chainWithRateLimitCheck(ServerWebExchange exchange, ReactiveFilterChain chain) {
        log.debug("reate-limit-check;method:{};uri:{}", exchange.getRequest().getMethod(), exchange.getRequest().getURI());
        var request = exchange.getRequest();
        var response = exchange.getResponse();
        var firstMatchOnly = filterConfig.getStrategy() == RateLimitConditionMatchingStrategy.FIRST;
        return Flux.fromIterable(filterConfig.getRateLimitChecks())
                .concatMap(check -> {
                    var params = new ExpressionParams<>(request);
                    Mono<RateLimitResultWrapper> wrapper = check instanceof ReactiveRateLimitCheck<ServerHttpRequest> reactive
                            ? reactive.rateLimitReactive(params, null)
                            : Mono.justOrEmpty(check.rateLimit(params, null));
                    return wrapper.flatMap(AbstractReactiveFilter::asyncResult).filter(result -> !result.isSkipped());
                })
                .takeUntil(result -> firstMatchOnly || !result.isConsumed())
                .reduce(this::reduceConsumptionProbe)
                .singleOptional()
                .flatMap(result -> result
                        .map(rateLimitResult -> handleConsumptionProbe(exchange, chain, response, rateLimitResult))
                        .orElseGet(() -> chain.apply(exchange)));
    }

    protected RateLimitResult reduceConsumptionProbe(RateLimitResult x, RateLimitResult y) {
        RateLimitResult result;
        if (!x.isConsumed()) {
            result = x;
        } else if (!y.isConsumed()) {
            result = y;
        } else {
            result = x.getRemainingTokens() < y.getRemainingTokens() ? x : y;
        }
        log.debug("reduce-probes;result-isConsumed:{};result-getremainingTokens:{};x-isConsumed:{};x-getremainingTokens{};y-isConsumed:{};y-getremainingTokens{}",
                result.isConsumed(), result.getRemainingTokens(),
                x.isConsumed(), x.getRemainingTokens(),
                y.isConsumed(), y.getRemainingTokens());
        return result;
    }

    protected Mono<Void> handleConsumptionProbe(ServerWebExchange exchange, ReactiveFilterChain chain,
                                                ServerHttpResponse response, RateLimitResult rateLimitResult) {
        log.debug("probe-results;isConsumed:{};remainingTokens:{};nanosToWaitForRefill:{};nanosToWaitForReset:{}",
                rateLimitResult.isConsumed(),
                rateLimitResult.getRemainingTokens(),
                rateLimitResult.getNanosToWaitForRefill(),
                rateLimitResult.getNanosToWaitForReset());

        var headerStyle = filterConfig.effectiveHeaderStyle();
        if (!rateLimitResult.isConsumed() && filterConfig.isDryRun()) {
            log.info("dry-run; rate limit would reject request; filter:{}", filterConfig.getUrl());
            return chain.apply(exchange);
        } else if (!rateLimitResult.isConsumed()) {
            // configured headers override the generated ones; headers which are already part of the response are kept
            Map<String, String> headers = new LinkedCaseInsensitiveMap<>();
            headers.putAll(RateLimitHeaders.forRejected(headerStyle, rateLimitResult));
            if (Boolean.FALSE.equals(filterConfig.getHideHttpResponseHeaders())) {
                headers.putAll(filterConfig.getHttpResponseHeaders());
            }
            headers.forEach((name, value) -> {
                if (!response.getHeaders().containsHeader(name)) {
                    response.getHeaders().set(name, value);
                }
            });
            if (filterConfig.getHttpResponseBody() != null) {
                response.setStatusCode(filterConfig.getHttpStatusCode());
                response.getHeaders().set("Content-Type", filterConfig.getHttpContentType());
                DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(filterConfig.getHttpResponseBody().getBytes(UTF_8));
                return response.writeWith(Flux.just(buffer));
            } else {
                return Mono.error(new ReactiveRateLimitException(filterConfig.getHttpStatusCode(), null));
            }
        }
        if (rateLimitResult.isConsumed()) {
            var headers = RateLimitHeaders.forConsumed(headerStyle, rateLimitResult);
            log.debug("add-rate-limit-headers;headers:{}", headers);
            headers.forEach((name, value) -> response.getHeaders().set(name, value));
        }

        return chain.apply(exchange)
                .then(Mono.defer(() ->
                        Mono.when(
                                filterConfig.getPostRateLimitChecks().stream()
                                        .map(rlc -> {
                                            if (rlc instanceof ReactivePostRateLimitCheck<ServerHttpRequest, ServerHttpResponse> reactive) {
                                                return reactive.rateLimitReactive(new ExpressionParams<>(exchange.getRequest()), response, null)
                                                        .flatMap(AbstractReactiveFilter::asyncResult);
                                            }
                                            var result = rlc.rateLimit(exchange.getRequest(), response);
                                            return result == null ? Mono.<RateLimitResult>empty() : asyncResult(result);
                                        })
                                        .toList()
                        )));
    }

    private static Mono<RateLimitResult> asyncResult(RateLimitResultWrapper wrapper) {
        return Mono.fromFuture(wrapper.getRateLimitResultCompletableFuture())
                .switchIfEmpty(Mono.error(new IllegalStateException("Asynchronous rate-limit result completed with null")));
    }
}
