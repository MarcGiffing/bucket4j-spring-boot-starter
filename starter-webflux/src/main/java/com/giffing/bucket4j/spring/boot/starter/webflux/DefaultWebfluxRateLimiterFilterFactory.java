package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public class DefaultWebfluxRateLimiterFilterFactory implements WebfluxRateLimiterFilterFactory {

    private final List<RateLimitResponseCustomizer> responseCustomizers;
    private final ObjectMapper objectMapper;

    public DefaultWebfluxRateLimiterFilterFactory() {
        this(List.of(), new ObjectMapper());
    }

    public DefaultWebfluxRateLimiterFilterFactory(List<RateLimitResponseCustomizer> responseCustomizers, ObjectMapper objectMapper) {
        this.responseCustomizers = responseCustomizers;
        this.objectMapper = objectMapper;
    }

    public WebfluxRateLimitFilter create(FilterConfiguration<ServerHttpRequest, ServerHttpResponse> filterConfig) {
        return new DefaultWebfluxRateLimitFilter(filterConfig, responseCustomizers, objectMapper);
    }

}
