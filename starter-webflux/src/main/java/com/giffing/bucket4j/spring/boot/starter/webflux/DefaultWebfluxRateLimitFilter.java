package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public class DefaultWebfluxRateLimitFilter extends AbstractReactiveFilter implements WebfluxRateLimitFilter {

    public DefaultWebfluxRateLimitFilter(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig) {
        super(filterConfig);
    }

    public DefaultWebfluxRateLimitFilter(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig,
                                         List<RateLimitResponseCustomizer> responseCustomizers, ObjectMapper objectMapper) {
        super(filterConfig, responseCustomizers, objectMapper);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (urlMatches(request)) {
            return chainWithRateLimitCheck(exchange, chain::filter);
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return getFilterConfig().getOrder();
    }


}
