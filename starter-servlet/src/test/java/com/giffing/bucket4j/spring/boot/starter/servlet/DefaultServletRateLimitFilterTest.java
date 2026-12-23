package com.giffing.bucket4j.spring.boot.starter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.servlet.config.Bucket4JAutoConfigurationServletFilterBeans;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@ExtendWith(MockitoExtension.class)
class DefaultServletRateLimitFilterTest {

    private DefaultServletRateLimitFilter filter;
    private FilterConfiguration<HttpServletRequest, HttpServletResponse> configuration;
    @Mock private RateLimitCheck<HttpServletRequest> rateLimitCheck1;
    @Mock private RateLimitCheck<HttpServletRequest> rateLimitCheck2;
    @Mock private RateLimitCheck<HttpServletRequest> rateLimitCheck3;


    @Mock private RateLimitResultWrapper rateLimitResultWrapper;
    @Mock private RateLimitResult rateLimitResult;

    @BeforeEach
    void setup() {
        lenient().when(rateLimitResult.isConsumed()).thenReturn(true);
        lenient().when(rateLimitResultWrapper.getRateLimitResult()).thenReturn(rateLimitResult);

        configuration = new FilterConfiguration<>();
        configuration.setRateLimitChecks(Arrays.asList(rateLimitCheck1, rateLimitCheck2, rateLimitCheck3));
        configuration.setUrl(".*");
        configuration.setHttpResponseHeaders(Map.of());
        filter = new DefaultServletRateLimitFilter(configuration);
    }

    @Test
    void should_execute_all_checks_when_using_RateLimitConditionMatchingStrategy_All() throws Exception {

        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(rateLimitResultWrapper);
        when(rateLimitCheck2.rateLimit(any(), any())).thenReturn(rateLimitResultWrapper);
        when(rateLimitCheck3.rateLimit(any(), any())).thenReturn(rateLimitResultWrapper);

        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get(("/test")));

        verify(rateLimitCheck1, times(1)).rateLimit(any(), any());
        verify(rateLimitCheck2, times(1)).rateLimit(any(), any());
        verify(rateLimitCheck3, times(1)).rateLimit(any(), any());
    }

    @Test
    void should_execute_first_check_when_using_RateLimitConditionMatchingStrategy_All_but_first_is_not_consumed() throws Exception {

        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(rateLimitResultWrapper);

        when(rateLimitResult.isConsumed()).thenReturn(false);

        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get(("/test")));

        verify(rateLimitCheck1, times(1)).rateLimit(any(), any());
        verify(rateLimitCheck2, times(0)).rateLimit(any(), any());
        verify(rateLimitCheck3, times(0)).rateLimit(any(), any());
    }

    @Test
    void should_execute_only_one_check_when_using_RateLimitConditionMatchingStrategy_FIRST() throws Exception {
        configuration.setStrategy(RateLimitConditionMatchingStrategy.FIRST);

        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(rateLimitResultWrapper);

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get(("/test")));


        verify(rateLimitCheck1, times(1)).rateLimit(any(), any());
        verify(rateLimitCheck2, times(0)).rateLimit(any(), any());
        verify(rateLimitCheck3, times(0)).rateLimit(any(), any());
    }
    @Test
    void should_set_rate_limit_headers_of_configured_style() throws Exception {
        configuration.setHeaderStyle(RateLimitHeaderStyle.BOTH);
        var result = RateLimitResult.builder()
                .consumed(true)
                .remainingTokens(3)
                .policies(List.of(new RateLimitPolicy("default", 5, Duration.ofMinutes(1))))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(result));

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get("/test"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "3"))
                .andExpect(header().string("RateLimit-Policy", "\"default\";q=5;w=60"))
                .andExpect(header().string("RateLimit", "\"default\";a=3"));
    }

    @Test
    void should_set_retry_after_headers_when_rate_limited() throws Exception {
        var result = RateLimitResult.builder()
                .consumed(false)
                .nanosToWaitForRefill(Duration.ofMillis(1500).toNanos())
                .build();
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(result));

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get("/test"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-Rate-Limit-Retry-After-Seconds", "1"))
                .andExpect(header().string("Retry-After", "2"))
                .andExpect(header().doesNotExist("RateLimit"));
    }

    @Test
    void should_return_problem_detail_and_apply_customizer() throws Exception {
        configuration.setProblemDetail(true);
        configuration.setHttpResponseBody("legacy");
        var rejected = RateLimitResult.builder().consumed(false)
                .nanosToWaitForRefill(Duration.ofSeconds(1).toNanos()).build();
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(rejected));
        RateLimitResponseCustomizer customizer = (request, result, response) -> {
            assertThat(((HttpServletRequest) request).getRequestURI()).isEqualTo("/test");
            assertThat(result).isSameAs(rejected);
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE);
            response.getHeaders().set("Localized", "yes");
            ((ProblemDetail) response.getBody()).setDetail("Bitte warten");
            ((ProblemDetail) response.getBody()).setProperty("reason", "quota");
        };
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RateLimitResponseCustomizer.class, () -> customizer);
            context.register(Bucket4JAutoConfigurationServletFilterBeans.class);
            context.refresh();
            filter = (DefaultServletRateLimitFilter) context.getBean(ServletRateLimiterFilterFactory.class).create(configuration);
        }

        var result = standaloneSetup(new TestController()).addFilters(filter).build()
                .perform(get("/test"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(header().string("Localized", "yes"))
                .andExpect(header().exists("Retry-After"))
                .andReturn();
        var body = new ObjectMapper().readTree(result.getResponse().getContentAsByteArray());
        assertThat(body.get("type").asString()).isEqualTo("about:blank");
        assertThat(body.get("status").asInt()).isEqualTo(503);
        assertThat(body.get("title").asString()).isEqualTo("Service Unavailable");
        assertThat(body.get("detail").asString()).isEqualTo("Bitte warten");
        assertThat(body.get("reason").asString()).isEqualTo("quota");
        assertThat(body.has("properties")).isFalse();
    }

    @Test
    void should_customize_legacy_response_without_problem_detail() throws Exception {
        configuration.setHttpResponseBody("original");
        configuration.setHttpContentType("text/plain");
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(RateLimitResult.rejectedResult()));
        filter = new DefaultServletRateLimitFilter(configuration, List.of((request, result, response) -> {
            response.setStatus(HttpStatus.FORBIDDEN);
            response.setBody("changed");
        }), new ObjectMapper());

        var result = standaloneSetup(new TestController()).addFilters(filter).build()
                .perform(get("/test")).andExpect(status().isForbidden()).andReturn();
        assertThat(result.getResponse().getContentAsString()).isEqualTo("changed");
    }

    @Test
    void should_continue_without_post_checks_when_dry_run_would_reject() throws Exception {
        configuration.setDryRun(true);
        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);
        configuration.setHttpResponseBody("rejected");
        configuration.setHttpResponseHeaders(Map.of("Rejected", "true"));
        PostRateLimitCheck<HttpServletRequest, HttpServletResponse> postCheck = mock(PostRateLimitCheck.class);
        configuration.setPostRateLimitChecks(List.of(postCheck));
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(RateLimitResult.rejectedResult()));

        standaloneSetup(new TestController()).addFilters(filter).build()
                .perform(get("/test"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(header().doesNotExist("Rejected"));

        verify(rateLimitCheck1).rateLimit(any(), any());
        verifyNoInteractions(rateLimitCheck2, rateLimitCheck3);
        verifyNoInteractions(postCheck);
    }

    @Test
    void should_hide_rate_limit_headers_independent_of_style() throws Exception {
        configuration.setHeaderStyle(RateLimitHeaderStyle.BOTH);
        configuration.setHideHttpResponseHeaders(true);
        var result = RateLimitResult.builder()
                .consumed(false)
                .nanosToWaitForRefill(Duration.ofSeconds(1).toNanos())
                .policies(List.of(new RateLimitPolicy("default", 5, Duration.ofMinutes(1))))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(result));

        standaloneSetup(new TestController())
                .addFilters(filter).build()
                .perform(get("/test"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().doesNotExist("X-Rate-Limit-Retry-After-Seconds"))
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(header().doesNotExist("RateLimit"));
    }


    @RestController
    private static class TestController {

        @GetMapping("/test")
        public String forward() {
            return "Hello World";
        }

    }

}
