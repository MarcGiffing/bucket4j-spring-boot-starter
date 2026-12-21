package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WebfluxRateLimitFilterTest {

    private DefaultWebfluxRateLimitFilter filter;
    private FilterConfiguration<ServerHttpRequest, ServerHttpResponse> configuration;

    @Mock
    private RateLimitCheck<ServerHttpRequest> rateLimitCheck1;

    @Mock
    private RateLimitCheck<ServerHttpRequest> rateLimitCheck2;

    @Mock
    private RateLimitCheck<ServerHttpRequest> rateLimitCheck3;

    @Mock
    private PostRateLimitCheck<ServerHttpRequest, ServerHttpResponse> postRateLimitCheck;

    @Mock
    private ServerWebExchange exchange;

    @Mock
    private WebFilterChain chain;

    @Mock
    private ServerHttpResponse serverHttpResponse;

    @BeforeEach
    void setup() throws URISyntaxException {
        var serverHttpRequest = mock(ServerHttpRequest.class);
        var uri = new URI("url");
        when(serverHttpRequest.getURI()).thenReturn(uri);

        when(exchange.getRequest()).thenReturn(serverHttpRequest);
        when(exchange.getResponse()).thenReturn(serverHttpResponse);
        lenient().when(serverHttpResponse.getHeaders()).thenReturn(new HttpHeaders());

        lenient().when(chain.filter(exchange)).thenReturn(Mono.empty());

        configuration = new FilterConfiguration<>();
        configuration.setRateLimitChecks(Arrays.asList(rateLimitCheck1, rateLimitCheck2, rateLimitCheck3));
        configuration.setPostRateLimitChecks(Collections.singletonList(postRateLimitCheck));
        configuration.setUrl(".*");
        filter = new DefaultWebfluxRateLimitFilter(configuration);
    }

    @Test
    void should_throw_rate_limit_exception_with_no_remaining_tokens() {

        configuration.setStrategy(RateLimitConditionMatchingStrategy.FIRST);

        rateLimitConfig(0L, rateLimitCheck1);

        AtomicBoolean hasRateLimitError = new AtomicBoolean(false);
        Mono<Void> result = filter.filter(exchange, chain)
                .onErrorResume(ReactiveRateLimitException.class, e -> {
                    hasRateLimitError.set(true);
                    return Mono.<Void>empty();
                });
        result.subscribe();
        Assertions.assertTrue(hasRateLimitError.get());
    }

    @Test
    void should_continue_and_run_post_checks_when_dry_run_would_reject() {
        configuration.setDryRun(true);
        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);
        configuration.setHttpResponseBody("rejected");
        configuration.setHttpResponseHeaders(Map.of("Rejected", "true"));
        rateLimitConfig(0L, rateLimitCheck1);

        filter.filter(exchange, chain).block();

        verify(rateLimitCheck1).rateLimit(any(), any());
        verifyNoInteractions(rateLimitCheck2, rateLimitCheck3);
        verify(chain).filter(exchange);
        verify(postRateLimitCheck).rateLimit(any(), any());
        assertFalse(serverHttpResponse.getHeaders().containsHeader("Retry-After"));
        assertFalse(serverHttpResponse.getHeaders().containsHeader("Rejected"));
        verify(serverHttpResponse, never()).setStatusCode(any());
    }

    @Test
    void should_wait_for_each_check_and_stop_at_the_first_denial_with_all() {
        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);

        var pendingCheck = new CompletableFuture<RateLimitResult>();
        when(rateLimitCheck1.rateLimit(any(), any())).thenReturn(new RateLimitResultWrapper(pendingCheck));
        rateLimitConfig(0L, rateLimitCheck2);

        var result = filter.filter(exchange, chain).toFuture();
        verify(rateLimitCheck1).rateLimit(any(), any());
        verifyNoInteractions(rateLimitCheck2, rateLimitCheck3);

        pendingCheck.complete(createRateLimitResult(30L));
        var failure = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
        assertInstanceOf(ReactiveRateLimitException.class, failure.getCause());
        verify(rateLimitCheck2).rateLimit(any(), any());
        verifyNoInteractions(rateLimitCheck3, chain);
    }

    @Test
    void should_execute_only_one_check_when_using_RateLimitConditionMatchingStrategy_FIRST() {

        configuration.setStrategy(RateLimitConditionMatchingStrategy.FIRST);

        rateLimitConfig(30L, rateLimitCheck1);
        rateLimitConfig(0L, rateLimitCheck2);
        rateLimitConfig(10L, rateLimitCheck3);

        var httpHeaders = mock(HttpHeaders.class);
        when(serverHttpResponse.getHeaders()).thenReturn(httpHeaders);

        Mono<Void> result = filter.filter(exchange, chain);
        result.block();

        final ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(httpHeaders).set(any(), captor.capture());

        List<String> values = captor.getAllValues();
        assertEquals("30", values.stream().findFirst().get());

        verify(rateLimitCheck1).rateLimit(any(), any());
        verify(rateLimitCheck2, times(0)).rateLimit(any(), any());
        verify(rateLimitCheck3, times(0)).rateLimit(any(), any());
    }

    @Test
    void should_execute_rate_limit_check_after_main_filter() {
        configuration.setStrategy(RateLimitConditionMatchingStrategy.ALL);

        rateLimitConfig(10L, rateLimitCheck1);
        rateLimitConfig(10L, rateLimitCheck2);
        rateLimitConfig(10L, rateLimitCheck3);

        var httpHeaders = mock(HttpHeaders.class);
        when(serverHttpResponse.getHeaders()).thenReturn(httpHeaders);
        when(serverHttpResponse.getStatusCode()).thenReturn(HttpStatusCode.valueOf(200));

        when(chain.filter(exchange)).thenReturn(Mono.defer(() -> {
            when(serverHttpResponse.getStatusCode()).thenReturn(HttpStatusCode.valueOf(401));
            return Mono.empty();
        }));

        var statusCode = new AtomicReference<>(serverHttpResponse.getStatusCode());
        configurePostRateLimit(postRateLimitCheck, Mono.defer(() -> {
            statusCode.set(serverHttpResponse.getStatusCode());
            return Mono.just(createRateLimitResult(0L));
        }));

        filter.filter(exchange, chain).block();

        assertEquals(HttpStatusCode.valueOf(401), statusCode.get());
    }

    @Test
    void should_fail_before_reactive_chain_when_result_is_synchronous() {
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(createRateLimitResult(0L)));

        var exception = assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block());
        Assertions.assertTrue(exception.getMessage().contains("Expected an asynchronous"));
        verify(chain, never()).filter(exchange);
    }

    @Test
    void should_continue_request_when_check_is_skipped() {
        filter.filter(exchange, chain).block();
        verify(chain).filter(exchange);
    }

    @Test
    void should_propagate_failed_async_check_without_running_chain() {
        var failure = new IllegalStateException("cache failed");
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.failedFuture(failure)));

        assertEquals(failure, assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block()));
        verify(chain, never()).filter(exchange);
    }

    @Test
    void should_fail_after_reactive_chain_when_post_check_is_synchronous() {
        rateLimitConfig(10L, rateLimitCheck1);
        configuration.setHideHttpResponseHeaders(true);
        var syncPostResult = new RateLimitResultWrapper(createRateLimitResult(0L));
        when(postRateLimitCheck.rateLimit(any(), any())).thenReturn(syncPostResult);

        var exception = assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block());
        Assertions.assertTrue(exception.getMessage().contains("Expected an asynchronous"));

        verify(chain).filter(exchange);
        verify(postRateLimitCheck).rateLimit(any(), any());
    }

    @Test
    void should_continue_with_next_check_when_async_result_is_skipped() {
        configuration.setStrategy(RateLimitConditionMatchingStrategy.FIRST);
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(RateLimitResult.skippedResult())));
        rateLimitConfig(0L, rateLimitCheck2);

        assertThrows(ReactiveRateLimitException.class, () -> filter.filter(exchange, chain).block());
        verify(rateLimitCheck2).rateLimit(any(), any());
        verify(chain, never()).filter(exchange);
    }

    @Test
    void should_fail_before_reactive_chain_when_async_result_is_null() {
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(null)));

        var exception = assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block());
        assertEquals("Asynchronous rate-limit result completed with null", exception.getMessage());
        verify(chain, never()).filter(exchange);
    }

    @Test
    void should_fail_after_reactive_chain_when_async_post_result_is_null() {
        rateLimitConfig(10L, rateLimitCheck1);
        configuration.setHideHttpResponseHeaders(true);
        when(postRateLimitCheck.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(null)));

        var exception = assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block());
        assertEquals("Asynchronous rate-limit result completed with null", exception.getMessage());
        verify(chain).filter(exchange);
    }

    @Test
    void should_propagate_failed_async_post_check_after_running_chain() {
        rateLimitConfig(10L, rateLimitCheck1);
        configuration.setHideHttpResponseHeaders(true);
        var failure = new IllegalStateException("post cache failed");
        when(postRateLimitCheck.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.failedFuture(failure)));

        assertEquals(failure, assertThrows(IllegalStateException.class, () -> filter.filter(exchange, chain).block()));
        verify(chain).filter(exchange);
    }

    @Test
    void should_set_retry_after_headers_when_rate_limited() {
        var headers = new HttpHeaders();
        when(serverHttpResponse.getHeaders()).thenReturn(headers);
        var result = RateLimitResult.builder()
                .consumed(false)
                .nanosToWaitForRefill(TimeUnit.MILLISECONDS.toNanos(1500))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(result)));

        assertThrows(ReactiveRateLimitException.class, () -> filter.filter(exchange, chain).block());

        assertEquals("1", headers.getFirst("X-Rate-Limit-Retry-After-Seconds"));
        assertEquals("2", headers.getFirst("Retry-After"));
    }

    @Test
    void should_prefer_configured_headers_over_generated_but_keep_existing_response_headers() {
        configuration.setHttpResponseHeaders(Map.of("retry-after", "42", "X-Existing", "configured"));
        var headers = new HttpHeaders();
        headers.set("X-Existing", "existing");
        when(serverHttpResponse.getHeaders()).thenReturn(headers);
        var result = RateLimitResult.builder()
                .consumed(false)
                .nanosToWaitForRefill(TimeUnit.SECONDS.toNanos(1))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(result)));

        assertThrows(ReactiveRateLimitException.class, () -> filter.filter(exchange, chain).block());

        assertEquals(List.of("42"), headers.get("Retry-After"));
        assertEquals(List.of("existing"), headers.get("X-Existing"));
        assertEquals("1", headers.getFirst("X-Rate-Limit-Retry-After-Seconds"));
    }

    @Test
    void should_not_overwrite_existing_response_headers_with_generated_headers() {
        configuration.setHttpResponseHeaders(Map.of("Retry-After", "42"));
        var headers = new HttpHeaders();
        headers.set("Retry-After", "existing");
        headers.set("X-Rate-Limit-Retry-After-Seconds", "existing");
        when(serverHttpResponse.getHeaders()).thenReturn(headers);
        var result = RateLimitResult.builder()
                .consumed(false)
                .nanosToWaitForRefill(TimeUnit.SECONDS.toNanos(1))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(result)));

        assertThrows(ReactiveRateLimitException.class, () -> filter.filter(exchange, chain).block());

        assertEquals(List.of("existing"), headers.get("Retry-After"));
        assertEquals(List.of("existing"), headers.get("X-Rate-Limit-Retry-After-Seconds"));
    }

    @Test
    void should_set_ietf_headers_when_configured() {
        configuration.setHeaderStyle(RateLimitHeaderStyle.IETF);
        var headers = new HttpHeaders();
        when(serverHttpResponse.getHeaders()).thenReturn(headers);
        var result = RateLimitResult.builder()
                .consumed(true)
                .remainingTokens(3)
                .policies(List.of(new RateLimitPolicy("default", 5, Duration.ofMinutes(1))))
                .build();
        when(rateLimitCheck1.rateLimit(any(), any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.completedFuture(result)));

        filter.filter(exchange, chain).block();

        assertEquals("\"default\";q=5;w=60", headers.getFirst("RateLimit-Policy"));
        assertEquals("\"default\";a=3", headers.getFirst("RateLimit"));
        assertNull(headers.getFirst("X-Rate-Limit-Remaining"));
    }

    private void rateLimitConfig(Long remainingTokens, RateLimitCheck<ServerHttpRequest> rateLimitCheck) {
        var consumptionHolder = mock(RateLimitResultWrapper.class);
        RateLimitResult rateLimitResult = createRateLimitResult(remainingTokens);
        lenient().when(consumptionHolder.getRateLimitResultCompletableFuture()).thenReturn(
                CompletableFuture.completedFuture(rateLimitResult));
        lenient().when(rateLimitCheck.rateLimit(any(), any())).thenReturn(consumptionHolder);
    }

    private void configurePostRateLimit(
            PostRateLimitCheck<ServerHttpRequest, ServerHttpResponse> rateLimitCheck,
            Mono<RateLimitResult> result) {
        var consumptionHolder = mock(RateLimitResultWrapper.class);

        lenient().when(consumptionHolder.getRateLimitResultCompletableFuture())
                .thenAnswer(invocation -> result.toFuture());
        lenient().when(rateLimitCheck.rateLimit(any(), any())).thenReturn(consumptionHolder);
    }

    private RateLimitResult createRateLimitResult(Long remainingTokens) {
        return RateLimitResult
                .builder()
                .consumed(remainingTokens > 0)
                .remainingTokens(remainingTokens)
                .build();
    }

}
