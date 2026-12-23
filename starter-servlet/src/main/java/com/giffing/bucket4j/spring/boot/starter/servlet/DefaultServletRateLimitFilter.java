package com.giffing.bucket4j.spring.boot.starter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponse;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseBody;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.header.RateLimitHeaders;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;

/**
 * Servlet {@link Filter} class to configure Bucket4j on each request.
 */
@Setter
@Slf4j
public class DefaultServletRateLimitFilter extends OncePerRequestFilter implements ServletRateLimitFilter {

    private FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig;
    private final List<RateLimitResponseCustomizer> responseCustomizers;
    private final ObjectMapper objectMapper;

    public DefaultServletRateLimitFilter(FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig) {
        this(filterConfig, List.of(), new ObjectMapper());
    }

    public DefaultServletRateLimitFilter(FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig,
                                         List<RateLimitResponseCustomizer> responseCustomizers, ObjectMapper objectMapper) {
        this.filterConfig = filterConfig;
        this.responseCustomizers = responseCustomizers;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().matches(filterConfig.getUrl());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        boolean allConsumed = true;
        RateLimitResult lowestRemaining = null;
        for (var rl : filterConfig.getRateLimitChecks()) {
            var wrapper = rl.rateLimit(new ExpressionParams<>(request), null);
            if (wrapper != null) {
                var rateLimitResult = wrapper.getRateLimitResult();
                if (rateLimitResult.isSkipped()) {
                    continue;
                }
                if (rateLimitResult.isConsumed()) {
                    if (lowestRemaining == null || rateLimitResult.getRemainingTokens() < lowestRemaining.getRemainingTokens()) {
                        lowestRemaining = rateLimitResult;
                    }
                } else {
                    allConsumed = false;
                    if (filterConfig.isDryRun()) {
                        log.info("dry-run; rate limit would reject request; filter:{}", filterConfig.getUrl());
                    } else {
                        handleHttpResponseOnRateLimiting(request, response, rateLimitResult);
                    }
                    break;
                }
                if (filterConfig.getStrategy().equals(RateLimitConditionMatchingStrategy.FIRST)) {
                    break;
                }
            }
        }

        if (allConsumed || filterConfig.isDryRun()) {
            if (allConsumed && lowestRemaining != null) {
                var headers = RateLimitHeaders.forConsumed(filterConfig.effectiveHeaderStyle(), lowestRemaining);
                log.debug("add-rate-limit-headers;headers:{}", headers);
                headers.forEach(response::setHeader);
            }
            filterChain.doFilter(request, response);
            if (allConsumed) {
                filterConfig.getPostRateLimitChecks()
                    .forEach(rlc -> {
                        var result = rlc.rateLimit(request, response);
                        if (result != null) {
                            log.debug("post-rate-limit;remaining-tokens:{}", result.getRateLimitResult().getRemainingTokens());
                        }
                    });
            }
        }

    }

    private void handleHttpResponseOnRateLimiting(HttpServletRequest request, HttpServletResponse httpResponse, RateLimitResult rateLimitResult) throws IOException {
        httpResponse.setStatus(filterConfig.getHttpStatusCode().value());
        RateLimitHeaders.forRejected(filterConfig.effectiveHeaderStyle(), rateLimitResult).forEach(httpResponse::setHeader);
        if (Boolean.FALSE.equals(filterConfig.getHideHttpResponseHeaders())) {
            filterConfig.getHttpResponseHeaders().forEach(httpResponse::setHeader);
        }
        if (filterConfig.isProblemDetail() || !responseCustomizers.isEmpty()) {
            var response = RateLimitResponse.from(filterConfig);
            httpResponse.getHeaderNames().forEach(name -> response.getHeaders().put(name, List.copyOf(httpResponse.getHeaders(name))));
            if (filterConfig.isProblemDetail()) {
                response.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON);
            }
            responseCustomizers.forEach(customizer -> customizer.customize(request, rateLimitResult, response));
            httpResponse.setStatus(response.getStatus().value());
            httpResponse.getHeaderNames().stream().filter(name -> !response.getHeaders().containsHeader(name))
                    .toList().forEach(name -> httpResponse.setHeader(name, null));
            response.getHeaders().forEach((name, values) -> {
                httpResponse.setHeader(name, null);
                values.forEach(value -> httpResponse.addHeader(name, value));
            });
            if (response.getBody() != null) {
                httpResponse.getOutputStream().write(RateLimitResponseBody.serialize(response, objectMapper));
            }
        } else if (filterConfig.getHttpResponseBody() != null) {
            httpResponse.setContentType(filterConfig.getHttpContentType());
            httpResponse.getWriter().append(filterConfig.getHttpResponseBody());
        }
    }


    @Override
    public int getOrder() {
        return filterConfig.getOrder();
    }
}
