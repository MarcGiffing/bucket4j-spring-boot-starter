package com.giffing.bucket4j.spring.boot.starter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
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

import java.io.IOException;

/**
 * Servlet {@link Filter} class to configure Bucket4j on each request.
 */
@Setter
@Slf4j
public class DefaultServletRateLimitFilter extends OncePerRequestFilter implements ServletRateLimitFilter {

    private FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig;

    public DefaultServletRateLimitFilter(FilterConfiguration<HttpServletRequest, HttpServletResponse> filterConfig) {
        this.filterConfig = filterConfig;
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
                        handleHttpResponseOnRateLimiting(response, rateLimitResult);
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

    private void handleHttpResponseOnRateLimiting(HttpServletResponse httpResponse, RateLimitResult rateLimitResult) throws IOException {
        httpResponse.setStatus(filterConfig.getHttpStatusCode().value());
        RateLimitHeaders.forRejected(filterConfig.effectiveHeaderStyle(), rateLimitResult).forEach(httpResponse::setHeader);
        if (Boolean.FALSE.equals(filterConfig.getHideHttpResponseHeaders())) {
            filterConfig.getHttpResponseHeaders().forEach(httpResponse::setHeader);
        }
        if (filterConfig.getHttpResponseBody() != null) {
            httpResponse.setContentType(filterConfig.getHttpContentType());
            httpResponse.getWriter().append(filterConfig.getHttpResponseBody());
        }
    }


    @Override
    public int getOrder() {
        return filterConfig.getOrder();
    }
}
