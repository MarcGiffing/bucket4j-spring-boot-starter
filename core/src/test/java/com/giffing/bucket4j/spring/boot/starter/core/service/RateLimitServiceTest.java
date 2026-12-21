package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricType;
import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Metrics;
import com.giffing.bucket4j.spring.boot.starter.context.properties.NamedPolicy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ConsumeRequest;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ExecutePredicateInstantiationException;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RateLimitServiceTest {

    @Test
    void selects_named_policy_with_expression_and_uses_matching_headers_and_bucket() {
        var factory = new DefaultListableBeanFactory();
        factory.registerSingleton("tiers", new TierSelector());
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), factory));
        service.setNamedPolicies(Map.of("free", policy(2, 1), "pro", policy(10, 3)));
        var proxy = mock(ProxyManagerWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(any())).thenReturn(consumedResult());
        var limit = RateLimit.builder().policyExpression("@tiers.select(#tier)").build();
        var checks = service.<String, String>configureRateLimit(policyConfig(limit, proxy));
        var free = new ExpressionParams<>("request").addParam("tier", "free");
        var pro = new ExpressionParams<>("request").addParam("tier", "pro");

        var freeResult = checks.getRateLimitChecks().get(0).rateLimit(free, null).getRateLimitResult();
        var proResult = checks.getRateLimitChecks().get(0).rateLimit(pro, null).getRateLimitResult();
        var requests = ArgumentCaptor.forClass(ConsumeRequest.class);
        verify(proxy, times(2)).tryConsumeAndReturnRemaining(requests.capture());
        assertThat(requests.getAllValues()).extracting(ConsumeRequest::key)
                .containsExactly("user:policy:4:free:1", "user:policy:3:pro:3");
        assertThat(requests.getAllValues()).extracting(r -> r.bucket().configuration().getBandwidths()[0].getCapacity())
                .containsExactly(2L, 10L);
        assertThat(freeResult.getPolicies().get(0).quota()).isEqualTo(2);
        assertThat(proResult.getPolicies().get(0).quota()).isEqualTo(10);
    }

    @Test
    void rejects_unknown_or_empty_policy_and_conflicting_sources() {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        service.setNamedPolicies(Map.of("free", policy(2, 1)));
        var proxy = mock(ProxyManagerWrapper.class);
        assertThatThrownBy(() -> service.configureRateLimit(policyConfig(RateLimit.builder().policy("missing").build(), proxy)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("missing");
        assertThatThrownBy(() -> service.configureRateLimit(policyConfig(RateLimit.builder().policy("free")
                .bandwidths(List.of(BandWidth.builder().capacity(1).time(1).unit(ChronoUnit.SECONDS).build())).build(), proxy)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exactly one");
        assertThatThrownBy(() -> service.configureRateLimit(policyConfig(RateLimit.builder()
                .policyExpression("#tier").postExecuteCondition("true").build(), proxy)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("post-execute-condition");
        var check = service.<String, Object>configureRateLimit(policyConfig(
                RateLimit.builder().policyExpression("#tier").build(), proxy)).getRateLimitChecks().get(0);
        assertThatThrownBy(() -> check.rateLimit(new ExpressionParams<>("request").addParam("tier", "missing"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("missing");
        assertThatThrownBy(() -> check.rateLimit(new ExpressionParams<>("request"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("empty");
        verifyNoInteractions(proxy);
    }

    @Test
    void static_policy_uses_its_own_bandwidth() {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        service.setNamedPolicies(Map.of("free", policy(2, 1)));
        var proxy = mock(ProxyManagerWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(any())).thenReturn(consumedResult());
        var checks = service.<String, String>configureRateLimit(policyConfig(
                RateLimit.builder().policy("free").postExecuteCondition("true").build(), proxy));
        var params = new ExpressionParams<>("request");
        checks.getRateLimitChecks().get(0).rateLimit(params, null);
        checks.getPostRateLimitChecks().get(0).rateLimit(params, "response", null);
        var request = ArgumentCaptor.forClass(ConsumeRequest.class);
        verify(proxy, times(2)).tryConsumeAndReturnRemaining(request.capture());
        assertThat(request.getAllValues()).extracting(ConsumeRequest::key)
                .containsExactly("user:policy:4:free:1", "user:policy:4:free:1");
        assertThat(request.getValue().key()).isEqualTo("user:policy:4:free:1");
        assertThat(request.getValue().bucket().configuration().getBandwidths()[0].getCapacity()).isEqualTo(2);
    }

    private static NamedPolicy policy(long capacity, long version) {
        var policy = new NamedPolicy();
        policy.setVersion(version);
        policy.setBandwidths(List.of(BandWidth.builder().capacity(capacity).time(1).unit(ChronoUnit.MINUTES).build()));
        return policy;
    }

    private static RateLimitService.RateLimitConfig<String> policyConfig(RateLimit limit, ProxyManagerWrapper proxy) {
        return RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(limit)).metricHandlers(List.of()).executePredicates(Map.of())
                .cacheName("buckets").proxyWrapper(proxy).keyFunction((rl, params) -> "user")
                .metrics(new Metrics()).build();
    }

    public static class TierSelector {
        public String select(String tier) {
            return tier;
        }
    }

    @Test
    void runtimeOverridesApplyPerCheckWithoutChangingTheBaseConfiguration() {
        RateLimitService service = new RateLimitService(
                new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        RateLimit base = RateLimit.builder()
                .executeCondition("true")
                .cacheKey("'base'")
                .numTokens(5)
                .tokensInheritanceStrategy(TokensInheritanceStrategy.PROPORTIONALLY)
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
        ProxyManagerWrapper proxy = mock(ProxyManagerWrapper.class);
        RateLimitResultWrapper result = consumedResult();
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenReturn(result);
        var config = RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(base))
                .metricHandlers(List.of())
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rateLimit, params) -> rateLimit.getCacheKey())
                .metrics(new Metrics())
                .build();
        var check = service.<String, Object>configureRateLimit(config).getRateLimitChecks().get(0);
        var params = new ExpressionParams<>("request");
        RateLimitOverride override = RateLimitOverride.builder()
                .executeCondition("true")
                .cacheKey("'override'")
                .build();

        assertThat(check.rateLimit(params, override)).satisfies(withPolicyOf10PerMinute(result));
        verify(proxy).tryConsumeAndReturnRemaining(requestMatching("'override'", 5, false, TokensInheritanceStrategy.PROPORTIONALLY));

        assertThat(check.rateLimit(params, null)).satisfies(withPolicyOf10PerMinute(result));
        verify(proxy).tryConsumeAndReturnRemaining(requestMatching("'base'", 5, false, TokensInheritanceStrategy.PROPORTIONALLY));

        assertThat(check.rateLimit(params, RateLimitOverride.builder().executeCondition("false").build())).isNull();
        verifyNoMoreInteractions(proxy);
        assertThat(base.getCacheKey()).isEqualTo("'base'");
        assertThat(base.getNumTokens()).isEqualTo(5);
        assertThat(base.getTokensInheritanceStrategy()).isEqualTo(TokensInheritanceStrategy.PROPORTIONALLY);
    }

    @Test
    void postCheckUsesSameOverrideAndExpressionVariablesAsPreCheck() {
        ExpressionService expressions = new ExpressionService(
                new SpelExpressionParser(), new DefaultListableBeanFactory());
        RateLimitService service = new RateLimitService(expressions);
        RateLimit base = RateLimit.builder()
                .executeCondition("false")
                .skipCondition("true")
                .postExecuteCondition("#allowed and #root == 'response'")
                .cacheKey("'base'")
                .numTokens(3)
                .tokensInheritanceStrategy(TokensInheritanceStrategy.PROPORTIONALLY)
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
        ProxyManagerWrapper proxy = mock(ProxyManagerWrapper.class);
        RateLimitResultWrapper result = consumedResult();
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenReturn(result);
        var config = RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(base))
                .metricHandlers(List.of())
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rateLimit, params) -> expressions.parseString(rateLimit.getCacheKey(), params))
                .metrics(new Metrics())
                .build();
        var checks = service.<String, String>configureRateLimit(config);
        var params = new ExpressionParams<>("request").addParam("user", "alice").addParam("allowed", true);
        var override = RateLimitOverride.builder()
                .cacheKey("#user")
                .executeCondition("#allowed")
                .skipCondition("false")
                .build();

        assertThat(checks.getRateLimitChecks().get(0).rateLimit(params, override)).satisfies(withPolicyOf10PerMinute(result));
        assertThat(checks.getPostRateLimitChecks().get(0).rateLimit(params, "response", override)).isSameAs(result);
        verify(proxy).tryConsumeAndReturnRemaining(requestMatching("alice", 3, true, TokensInheritanceStrategy.PROPORTIONALLY));
        verify(proxy).tryConsumeAndReturnRemaining(requestMatching("alice", 3, false, TokensInheritanceStrategy.PROPORTIONALLY));

        assertThat(checks.getPostRateLimitChecks().get(0).rateLimit(params, "other", override)).isNull();
        assertThat(checks.getPostRateLimitChecks().get(0).rateLimit(params, "response",
                RateLimitOverride.builder().skipCondition("true").build())).isNull();
        verifyNoMoreInteractions(proxy);
        assertThat(base.getCacheKey()).isEqualTo("'base'");
        assertThat(base.getExecuteCondition()).isEqualTo("false");
        assertThat(base.getSkipCondition()).isEqualTo("true");
    }

    @Test
    void postCheckWithoutOverrideAcceptsRequestAndResponse() {
        ExpressionService expressions = new ExpressionService(
                new SpelExpressionParser(), new DefaultListableBeanFactory());
        RateLimitService service = new RateLimitService(expressions);
        RateLimit base = RateLimit.builder()
                .cacheKey("#root")
                .postExecuteCondition("#root == 'consume'")
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
        ProxyManagerWrapper proxy = mock(ProxyManagerWrapper.class);
        RateLimitResultWrapper result = consumedResult();
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenReturn(result);
        var config = RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(base))
                .metricHandlers(List.of())
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rateLimit, params) -> expressions.parseString(rateLimit.getCacheKey(), params))
                .metrics(new Metrics())
                .build();
        var postCheck = service.<String, String>configureRateLimit(config).getPostRateLimitChecks().get(0);

        assertThat(postCheck.rateLimit("request-key", "free")).isNull();
        assertThat(postCheck.rateLimit("request-key", "consume")).isSameAs(result);
        verify(proxy).tryConsumeAndReturnRemaining(requestMatching("request-key", base.getNumTokens(), false, base.getTokensInheritanceStrategy()));
        verifyNoMoreInteractions(proxy);
    }

    @Test
    void should_propagate_cache_error_and_count_metric_with_throw() {
        var metricHandler = mock(MetricHandler.class);
        var failure = new IllegalStateException("cache down");
        var proxy = failingProxy(failure);
        var check = cacheErrorCheck(proxy, CacheErrorStrategy.THROW, metricHandler, null);

        assertThatThrownBy(() -> check.rateLimit(new ExpressionParams<>("request"), null)).isSameAs(failure);
        verify(metricHandler).handle(eq(MetricType.CACHE_ERROR_COUNTER), eq("buckets"), eq(1L), any());
    }

    @Test
    void should_skip_rate_limit_on_cache_error_with_allow() {
        var check = cacheErrorCheck(failingProxy(new IllegalStateException("cache down")), CacheErrorStrategy.ALLOW, mock(MetricHandler.class), null);

        assertThat(check.rateLimit(new ExpressionParams<>("request"), null)).isNull();
    }

    @Test
    void should_reject_request_on_cache_error_with_deny() {
        var check = cacheErrorCheck(failingProxy(new IllegalStateException("cache down")), CacheErrorStrategy.DENY, mock(MetricHandler.class), null);

        var result = check.rateLimit(new ExpressionParams<>("request"), null);

        assertThat(result.getRateLimitResult().isConsumed()).isFalse();
        assertThat(result.getRateLimitResult().isSkipped()).isFalse();
    }

    @Test
    void should_skip_post_check_on_cache_error_with_deny() {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        var config = cacheErrorConfig(failingProxy(new IllegalStateException("cache down")), CacheErrorStrategy.DENY,
                mock(MetricHandler.class), "true");
        var postCheck = service.<String, String>configureRateLimit(config).getPostRateLimitChecks().get(0);

        assertThat(postCheck.rateLimit("request", "response")).isNull();
    }

    @Test
    void should_return_skipped_async_result_on_cache_error_with_allow() {
        var check = cacheErrorCheck(asyncFailingProxy(new IllegalStateException("cache down")), CacheErrorStrategy.ALLOW, mock(MetricHandler.class), null);

        var result = check.rateLimit(new ExpressionParams<>("request"), null).getRateLimitResultCompletableFuture().join();

        assertThat(result.isSkipped()).isTrue();
    }

    @Test
    void should_return_rejected_async_result_on_cache_error_with_deny() {
        var metricHandler = mock(MetricHandler.class);
        var check = cacheErrorCheck(asyncFailingProxy(new IllegalStateException("cache down")), CacheErrorStrategy.DENY, metricHandler, null);

        var result = check.rateLimit(new ExpressionParams<>("request"), null).getRateLimitResultCompletableFuture().join();

        assertThat(result.isConsumed()).isFalse();
        assertThat(result.isSkipped()).isFalse();
        verify(metricHandler).handle(eq(MetricType.CACHE_ERROR_COUNTER), eq("buckets"), eq(1L), any());
    }

    @Test
    void should_keep_failed_async_result_and_count_metric_with_throw() {
        var metricHandler = mock(MetricHandler.class);
        var failure = new IllegalStateException("cache down");
        var check = cacheErrorCheck(asyncFailingProxy(failure), CacheErrorStrategy.THROW, metricHandler, null);

        var future = check.rateLimit(new ExpressionParams<>("request"), null).getRateLimitResultCompletableFuture();

        assertThat(future).isCompletedExceptionally();
        assertThatThrownBy(future::join).hasCause(failure);
        verify(metricHandler).handle(eq(MetricType.CACHE_ERROR_COUNTER), eq("buckets"), eq(1L), any());
    }

    private static RateLimitResultWrapper consumedResult() {
        return new RateLimitResultWrapper(RateLimitResult.builder().consumed(true).remainingTokens(7).build());
    }

    private static Consumer<RateLimitResultWrapper> withPolicyOf10PerMinute(RateLimitResultWrapper expected) {
        return actual -> assertThat(actual.getRateLimitResult()).isEqualTo(expected.getRateLimitResult().toBuilder()
                .policies(List.of(new RateLimitPolicy("10-in-60s", 10, Duration.ofMinutes(1))))
                .build());
    }

    private static ConsumeRequest requestMatching(String key, int numTokens, boolean estimation, TokensInheritanceStrategy strategy) {
        return argThat(request -> request.key().equals(key)
                && request.numTokens() == numTokens
                && request.estimation() == estimation
                && request.maxWait() == null
                && request.bucket().configVersion() == 0L
                && request.bucket().tokensInheritanceStrategy() == strategy);
    }

    private static ProxyManagerWrapper failingProxy(RuntimeException failure) {
        ProxyManagerWrapper proxy = mock(ProxyManagerWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenThrow(failure);
        return proxy;
    }

    private static ProxyManagerWrapper asyncFailingProxy(RuntimeException failure) {
        ProxyManagerWrapper proxy = mock(ProxyManagerWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenReturn(new RateLimitResultWrapper(CompletableFuture.failedFuture(failure)));
        return proxy;
    }

    private static RateLimitCheck<String> cacheErrorCheck(ProxyManagerWrapper proxy, CacheErrorStrategy strategy,
                                                          MetricHandler metricHandler, String postExecuteCondition) {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        return service.<String, Object>configureRateLimit(cacheErrorConfig(proxy, strategy, metricHandler, postExecuteCondition))
                .getRateLimitChecks().get(0);
    }

    private static RateLimitService.RateLimitConfig<String> cacheErrorConfig(ProxyManagerWrapper proxy, CacheErrorStrategy strategy,
                                                                             MetricHandler metricHandler, String postExecuteCondition) {
        var rateLimit = RateLimit.builder()
                .cacheKey("'key'")
                .postExecuteCondition(postExecuteCondition)
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
        return RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(rateLimit))
                .metricHandlers(List.of(metricHandler))
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rl, params) -> rl.getCacheKey())
                .metrics(new Metrics())
                .onCacheError(strategy)
                .build();
    }

    @Test
    void should_calculate_next_aligned_refill_in_zone() {
        var bandWidth = BandWidth.builder().zone(ZoneId.of("Europe/Berlin")).build();

        var next = RateLimitService.nextAlignedRefill(bandWidth, Duration.ofDays(1), Instant.parse("2024-06-15T10:00:00Z"));

        assertThat(next).isEqualTo(Instant.parse("2024-06-15T22:00:00Z"));
    }

    @Test
    void should_calculate_next_aligned_refill_with_time_of_first_refill() {
        var hourly = BandWidth.builder().timeOfFirstRefill(LocalTime.of(0, 30)).build();
        var daily = BandWidth.builder().timeOfFirstRefill(LocalTime.of(23, 0)).build();
        var now = Instant.parse("2024-06-15T10:45:00Z");

        assertThat(RateLimitService.nextAlignedRefill(hourly, Duration.ofHours(1), now)).isEqualTo(Instant.parse("2024-06-15T11:30:00Z"));
        assertThat(RateLimitService.nextAlignedRefill(daily, Duration.ofDays(1), now)).isEqualTo(Instant.parse("2024-06-15T23:00:00Z"));
        assertThat(RateLimitService.nextAlignedRefill(hourly, Duration.ofHours(1), Instant.parse("2024-06-15T11:30:00Z")))
                .isEqualTo(Instant.parse("2024-06-15T12:30:00Z"));
    }

    @Test
    void should_create_aligned_bandwidth_and_recalculate_after_refill() {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        service.setClock(Clock.fixed(Instant.parse("2024-06-15T10:00:00Z"), ZoneOffset.UTC));
        var rateLimit = RateLimit.builder()
                .cacheKey("'key'")
                .bandwidths(List.of(BandWidth.builder().capacity(100).time(1).unit(ChronoUnit.DAYS)
                        .refillSpeed(RefillSpeed.INTERVAL_ALIGNED).adaptiveInitialTokens(true).build()))
                .build();
        var proxy = mock(ProxyManagerWrapper.class);
        var config = RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(rateLimit))
                .metricHandlers(List.of())
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rl, params) -> rl.getCacheKey())
                .metrics(new Metrics())
                .build();
        var check = service.<String, Object>configureRateLimit(config).getRateLimitChecks().get(0);
        var captor = ArgumentCaptor.forClass(ConsumeRequest.class);

        check.rateLimit(new ExpressionParams<>("request"), null);
        check.rateLimit(new ExpressionParams<>("request"), null);
        service.setClock(Clock.fixed(Instant.parse("2024-06-16T00:00:00Z"), ZoneOffset.UTC));
        check.rateLimit(new ExpressionParams<>("request"), null);

        verify(proxy, times(3)).tryConsumeAndReturnRemaining(captor.capture());
        var configurations = captor.getAllValues().stream().map(request -> request.bucket().configuration()).toList();
        var bandwidth = configurations.get(0).getBandwidths()[0];
        assertThat(bandwidth.isIntervallyAligned()).isTrue();
        assertThat(bandwidth.isUseAdaptiveInitialTokens()).isTrue();
        assertThat(bandwidth.getTimeOfFirstRefillMillis()).isEqualTo(Instant.parse("2024-06-16T00:00:00Z").toEpochMilli());
        assertThat(configurations.get(1)).isSameAs(configurations.get(0));
        assertThat(configurations.get(2).getBandwidths()[0].getTimeOfFirstRefillMillis())
                .isEqualTo(Instant.parse("2024-06-17T00:00:00Z").toEpochMilli());
    }

    @Test
    void should_pass_max_wait_time_and_scheduler_to_proxy_wrapper() {
        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        Supplier<ScheduledExecutorService> scheduler = () -> mock(ScheduledExecutorService.class);
        service.setMaxWaitScheduler(scheduler);
        var rateLimit = RateLimit.builder()
                .cacheKey("'key'")
                .maxWaitTime(Duration.ofMillis(500))
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
        var proxy = mock(ProxyManagerWrapper.class);
        var result = consumedResult();
        when(proxy.tryConsumeAndReturnRemaining(any()))
                .thenReturn(result);
        var config = RateLimitService.RateLimitConfig.<String>builder()
                .rateLimits(List.of(rateLimit))
                .metricHandlers(List.of())
                .executePredicates(Map.of())
                .cacheName("buckets")
                .proxyWrapper(proxy)
                .keyFunction((rl, params) -> rl.getCacheKey())
                .metrics(new Metrics())
                .build();
        var check = service.<String, Object>configureRateLimit(config).getRateLimitChecks().get(0);

        assertThat(check.rateLimit(new ExpressionParams<>("request"), null)).satisfies(withPolicyOf10PerMinute(result));
        verify(proxy).tryConsumeAndReturnRemaining(argThat(request -> request.key().equals("'key'")
                && !request.estimation()
                && request.maxWait().duration().equals(Duration.ofMillis(500))
                && request.maxWait().scheduler() == scheduler));
        verifyNoMoreInteractions(proxy);
    }

    @Test
    void missingPredicateProducesSpecificException() {
        ExpressionService expressionService = mock(ExpressionService.class);
        RateLimitService service = new RateLimitService(expressionService);
        ExecutePredicateDefinition definition = new ExecutePredicateDefinition("MISSING=value");

        assertThatThrownBy(() -> service.createPredicate(definition, Map.of()))
                .isInstanceOf(ExecutePredicateInstantiationException.class)
                .hasMessageContaining("MISSING");
    }

    @Test
    void predicatesAreInitializedIndependentlyForEachDefinition() {
        var service = new RateLimitService(mock(ExpressionService.class));
        var registered = new ConfigurablePredicate();
        Map<String, ExecutePredicate<String>> predicates = Map.of("CONFIGURABLE", registered);
        var first = service.createPredicate(new ExecutePredicateDefinition("CONFIGURABLE=first"), predicates);
        var second = service.createPredicate(new ExecutePredicateDefinition("CONFIGURABLE=second"), predicates);

        assertThat(first.test("first")).isTrue();
        assertThat(first.test("second")).isFalse();
        assertThat(second.test("second")).isTrue();
        assertThat(second.test("first")).isFalse();
        assertThat(registered.value).isNull();
    }

    @Test
    void missingNoArgumentConstructorReportsUnderlyingCause() {
        var service = new RateLimitService(mock(ExpressionService.class));
        Map<String, ExecutePredicate<String>> predicates = Map.of("DEPENDENT", new DependentPredicate("value"));

        assertThatThrownBy(() -> service.createPredicate(new ExecutePredicateDefinition("DEPENDENT=value"), predicates))
                .isInstanceOf(ExecutePredicateInstantiationException.class)
                .hasMessageContaining("DEPENDENT")
                .hasCauseInstanceOf(NoSuchMethodException.class);
    }

    @Test
    void throwingConstructorPreservesOriginalCause() {
        var service = new RateLimitService(mock(ExpressionService.class));
        var registered = new ThrowingPredicate("registered");
        Map<String, ExecutePredicate<String>> predicates = Map.of("THROWING", registered);

        assertThatThrownBy(() -> service.createPredicate(new ExecutePredicateDefinition("THROWING=value"), predicates))
                .isInstanceOf(ExecutePredicateInstantiationException.class)
                .hasMessageContaining("THROWING")
                .hasCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("constructor failed");
    }

    public static class ConfigurablePredicate extends ExecutePredicate<String> {
        private String value;

        @Override public String name() { return "CONFIGURABLE"; }
        @Override public boolean test(String request) { return request.equals(value); }
        @Override protected ExecutePredicate<String> parseSimpleConfig(String config) {
            value = config;
            return this;
        }
    }

    public static class DependentPredicate extends ConfigurablePredicate {
        public DependentPredicate(String dependency) {}
    }

    public static class ThrowingPredicate extends ConfigurablePredicate {
        public ThrowingPredicate(String ignored) {}
        public ThrowingPredicate() { throw new IllegalStateException("constructor failed"); }
    }
}
