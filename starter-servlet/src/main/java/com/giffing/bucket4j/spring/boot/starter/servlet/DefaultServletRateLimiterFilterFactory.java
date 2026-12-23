package com.giffing.bucket4j.spring.boot.starter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public class DefaultServletRateLimiterFilterFactory implements ServletRateLimiterFilterFactory {

    private final List<RateLimitResponseCustomizer> responseCustomizers;
    private final ObjectMapper objectMapper;

    public DefaultServletRateLimiterFilterFactory() {
        this(List.of(), new ObjectMapper());
    }

    public DefaultServletRateLimiterFilterFactory(List<RateLimitResponseCustomizer> responseCustomizers, ObjectMapper objectMapper) {
        this.responseCustomizers = responseCustomizers;
        this.objectMapper = objectMapper;
    }

    public ServletRateLimitFilter create(FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig) {
        return new DefaultServletRateLimitFilter(filterConfig, responseCustomizers, objectMapper);
    }

}
