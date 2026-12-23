package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponse;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseBody;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.header.RateLimitHeaders;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static java.nio.charset.StandardCharsets.UTF_8;

@Data
@Slf4j
public class AbstractReactiveFilter {

    private FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig;
    private final List<RateLimitResponseCustomizer> responseCustomizers;
    private final ObjectMapper objectMapper;

    public AbstractReactiveFilter(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig) {
        this(filterConfig, List.of(), new ObjectMapper());
    }

    public AbstractReactiveFilter(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig,
                                  List<RateLimitResponseCustomizer> responseCustomizers, ObjectMapper objectMapper) {
        this.filterConfig = filterConfig;
        this.responseCustomizers = responseCustomizers;
        this.objectMapper = objectMapper;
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
                    var wrapper = check.rateLimit(new ExpressionParams<>(request), null);
                    return wrapper == null ? Mono.empty() : asyncResult(wrapper).filter(result -> !result.isSkipped());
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
            if (filterConfig.isProblemDetail() || !responseCustomizers.isEmpty()) {
                var customized = RateLimitResponse.from(filterConfig);
                customized.getHeaders().putAll(response.getHeaders());
                if (filterConfig.isProblemDetail()) {
                    customized.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON);
                }
                responseCustomizers.forEach(customizer -> customizer.customize(exchange.getRequest(), rateLimitResult, customized));
                response.setStatusCode(customized.getStatus());
                response.getHeaders().clear();
                response.getHeaders().putAll(customized.getHeaders());
                if (customized.getBody() == null) {
                    return response.setComplete();
                }
                DataBuffer buffer = response.bufferFactory().wrap(RateLimitResponseBody.serialize(customized, objectMapper));
                return response.writeWith(Mono.just(buffer));
            } else if (filterConfig.getHttpResponseBody() != null) {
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
                                        .map(rlc -> rlc.rateLimit(exchange.getRequest(), response))
                                        .filter(Objects::nonNull)
                                        .map(AbstractReactiveFilter::asyncResult)
                                        .toList()
                        )));
    }

    private static Mono<RateLimitResult> asyncResult(RateLimitResultWrapper wrapper) {
        return Mono.fromFuture(wrapper.getRateLimitResultCompletableFuture())
                .switchIfEmpty(Mono.error(new IllegalStateException("Asynchronous rate-limit result completed with null")));
    }
}
