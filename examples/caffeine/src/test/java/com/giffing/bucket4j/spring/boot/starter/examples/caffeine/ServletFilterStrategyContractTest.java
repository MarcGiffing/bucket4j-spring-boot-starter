package com.giffing.bucket4j.spring.boot.starter.examples.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.general.tests.filter.FilterStrategyContract;
import com.giffing.bucket4j.spring.boot.starter.servlet.DefaultServletRateLimitFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.List;

class ServletFilterStrategyContractTest extends FilterStrategyContract {

    @Override
    protected int filter(RateLimitConditionMatchingStrategy strategy, List<Rule> rules)
            throws ServletException, IOException {
        var config = FilterStrategyContract.<HttpServletRequest, HttpServletResponse>configuration(
                strategy, rules, RateLimitResultWrapper::new);
        var response = new MockHttpServletResponse();
        new DefaultServletRateLimitFilter(config).doFilter(new MockHttpServletRequest("GET", "/test"), response,
                (request, ignored) -> response.setStatus(HttpStatus.NO_CONTENT.value()));
        return response.getStatus();
    }
}
