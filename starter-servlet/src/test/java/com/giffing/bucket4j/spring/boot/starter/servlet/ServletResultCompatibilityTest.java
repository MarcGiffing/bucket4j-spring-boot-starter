package com.giffing.bucket4j.spring.boot.starter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServletResultCompatibilityTest {
    private final FilterConfiguration<HttpServletRequest, HttpServletResponse> config = new FilterConfiguration<>();
    private final DefaultServletRateLimitFilter filter = new DefaultServletRateLimitFilter(config);

    ServletResultCompatibilityTest() {
        config.setUrl(".*");
    }

    @Test
    void should_stop_request_when_synchronous_result_is_denied() throws Exception {
        config.addRateLimitCheck((params, override) -> new RateLimitResultWrapper(denied()));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/test"), response, chain);
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void should_fail_before_servlet_chain_when_result_is_asynchronous() {
        config.addRateLimitCheck((params, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(denied())));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/test"), response, chain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Expected a synchronous").hasMessageContaining("asynchronous");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void should_continue_request_when_check_is_skipped() throws Exception {
        config.addRateLimitCheck((params, override) -> null);
        var chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/test"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void should_fail_after_request_when_post_check_is_asynchronous() {
        config.addPostRateLimitCheck((params, response, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(denied())));
        var chain = new MockFilterChain();
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/test"),
                new MockHttpServletResponse(), chain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Expected a synchronous").hasMessageContaining("asynchronous");
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void should_complete_request_when_post_check_is_synchronous() throws Exception {
        config.addPostRateLimitCheck((params, response, override) -> new RateLimitResultWrapper(denied()));
        var chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/test"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }

    private static RateLimitResult denied() {
        return RateLimitResult.builder().consumed(false).build();
    }
}
