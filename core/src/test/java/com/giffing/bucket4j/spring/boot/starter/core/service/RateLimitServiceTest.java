package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicate;
import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Metrics;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ExecutePredicateInstantiationException;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class RateLimitServiceTest {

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
        RateLimitResultWrapper result = mock(RateLimitResultWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(
                anyString(), anyInt(), anyBoolean(), any(), any(), anyLong(), any()))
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

        assertThat(check.rateLimit(params, override)).isSameAs(result);
        verify(proxy).tryConsumeAndReturnRemaining(eq("'override'"), eq(5), eq(false),
                any(), any(), eq(0L), eq(TokensInheritanceStrategy.PROPORTIONALLY));

        assertThat(check.rateLimit(params, null)).isSameAs(result);
        verify(proxy).tryConsumeAndReturnRemaining(eq("'base'"), eq(5), eq(false),
                any(), any(), eq(0L), eq(TokensInheritanceStrategy.PROPORTIONALLY));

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
        RateLimitResultWrapper result = mock(RateLimitResultWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(
                anyString(), anyInt(), anyBoolean(), any(), any(), anyLong(), any()))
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

        assertThat(checks.getRateLimitChecks().get(0).rateLimit(params, override)).isSameAs(result);
        assertThat(checks.getPostRateLimitChecks().get(0).rateLimit(params, "response", override)).isSameAs(result);
        verify(proxy).tryConsumeAndReturnRemaining(eq("alice"), eq(3), eq(true),
                any(), any(), eq(0L), eq(TokensInheritanceStrategy.PROPORTIONALLY));
        verify(proxy).tryConsumeAndReturnRemaining(eq("alice"), eq(3), eq(false),
                any(), any(), eq(0L), eq(TokensInheritanceStrategy.PROPORTIONALLY));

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
        RateLimitResultWrapper result = mock(RateLimitResultWrapper.class);
        when(proxy.tryConsumeAndReturnRemaining(
                anyString(), anyInt(), anyBoolean(), any(), any(), anyLong(), any()))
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
        verify(proxy).tryConsumeAndReturnRemaining(eq("request-key"), eq(base.getNumTokens()), eq(false),
                any(), any(), eq(0L), eq(base.getTokensInheritanceStrategy()));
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
