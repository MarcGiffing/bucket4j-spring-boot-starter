package com.giffing.bucket4j.spring.boot.starter.async.aop.aspect;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AsyncRateLimitAspectTest {

    private final TestTarget target = new TestTarget();
    private final AsyncRateLimitAspect aspect = new AsyncRateLimitAspect(null, null, null, List.of(), () -> false);
    private final ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
    private final MethodSignature signature = mock(MethodSignature.class);

    @BeforeEach
    void setUp() {
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(target);
        when(joinPoint.getArgs()).thenReturn(new Object[0]);
    }

    @Test
    void should_defer_mono_method_invocation_until_subscription() throws Throwable {
        Method method = TestTarget.class.getMethod("mono");
        configureMethod(method, emptyConfig());
        when(joinPoint.proceed()).thenReturn(Mono.just("result"));

        Mono<?> result = (Mono<?>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        verify(joinPoint, never()).proceed();
        assertThat(result.block()).isEqualTo("result");
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void should_apply_post_rate_limit_when_mono_completes_empty() throws Throwable {
        Method method = TestTarget.class.getMethod("emptyMono");
        AtomicInteger checks = new AtomicInteger();
        PostRateLimitCheck<Method, Object> postCheck = (params, response, override) -> {
            checks.incrementAndGet();
            assertThat(response).isNull();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(
                    RateLimitResult.builder().consumed(true).remainingTokens(1).build()));
        };
        configureMethod(method, config(List.of(), List.of(postCheck)));
        when(joinPoint.proceed()).thenReturn(Mono.empty());

        Mono<?> result = (Mono<?>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        assertThat(result.blockOptional()).isEmpty();
        assertThat(checks).hasValue(1);
    }

    @Test
    void should_apply_flux_post_rate_limit_once_on_first_matching_element() throws Throwable {
        Method method = TestTarget.class.getMethod("flux");
        AtomicInteger checks = new AtomicInteger();
        AtomicInteger tokenConsumptions = new AtomicInteger();
        PostRateLimitCheck<Method, Object> postCheck = (params, response, override) -> {
            checks.incrementAndGet();
            if (!"match".equals(response)) {
                return null;
            }
            tokenConsumptions.incrementAndGet();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(
                    RateLimitResult.builder().consumed(true).remainingTokens(1).build()));
        };
        configureMethod(method, config(List.of(), List.of(postCheck)));
        when(joinPoint.proceed()).thenReturn(Flux.just("miss", "match", "match-again"));

        Flux<?> result = (Flux<?>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        assertThat(result.collectList().block()).isEqualTo(List.of("miss", "match", "match-again"));
        assertThat(checks).hasValue(2);
        assertThat(tokenConsumptions).hasValue(1);
    }

    @Test
    void should_apply_flux_post_rate_limit_when_flux_completes_empty() throws Throwable {
        Method method = TestTarget.class.getMethod("flux");
        AtomicInteger checks = new AtomicInteger();
        PostRateLimitCheck<Method, Object> postCheck = (params, response, override) -> {
            checks.incrementAndGet();
            assertThat(response).isNull();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(
                    RateLimitResult.builder().consumed(true).remainingTokens(1).build()));
        };
        configureMethod(method, config(List.of(), List.of(postCheck)));
        when(joinPoint.proceed()).thenReturn(Flux.empty());

        Flux<?> result = (Flux<?>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        assertThat(result.collectList().block()).isEmpty();
        assertThat(checks).hasValue(1);
    }

    @Test
    void should_invoke_completion_stage_fallback_when_rate_limit_is_rejected() throws Throwable {
        Method method = TestTarget.class.getMethod("futureWithFallback", String.class);
        RateLimitCheck<Method> rejected = (params, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(RateLimitResult.rejectedResult()));
        configureMethod(method, config(List.of(rejected), List.of()));
        when(signature.getMethod()).thenReturn(TestTargetContract.class.getMethod("futureWithFallback", String.class));
        when(signature.getParameterNames()).thenReturn(new String[]{"value"});
        when(signature.getParameterTypes()).thenReturn(new Class<?>[]{String.class});
        when(joinPoint.getArgs()).thenReturn(new Object[]{"input"});

        @SuppressWarnings("unchecked")
        CompletableFuture<String> result = (CompletableFuture<String>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        assertThat(result.join()).isEqualTo("fallback:input");
        verify(joinPoint, never()).proceed();
    }

    @Test
    void should_resolve_implementation_annotation_and_fallback_through_jdk_proxy() throws NoSuchMethodException {
        Method method = TestTarget.class.getMethod("futureWithFallback", String.class);
        RateLimitCheck<Method> rejected = (params, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(RateLimitResult.rejectedResult()));
        configureMethod(method, config(List.of(rejected), List.of()));
        var proxyFactory = new AspectJProxyFactory(target);
        proxyFactory.setInterfaces(TestTargetContract.class);
        proxyFactory.addAspect(aspect);
        TestTargetContract proxy = (TestTargetContract) proxyFactory.getProxy();

        assertThat(proxy.futureWithFallback("input").join()).isEqualTo("fallback:input");
    }

    @Test
    void should_return_completion_stage_result_after_async_rate_limit_check() throws Throwable {
        Method method = TestTarget.class.getMethod("future");
        configureMethod(method, emptyConfig());
        when(joinPoint.proceed()).thenReturn(CompletableFuture.completedFuture("result"));

        @SuppressWarnings("unchecked")
        CompletableFuture<String> result = (CompletableFuture<String>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        assertThat(result.join()).isEqualTo("result");
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void should_reject_completion_stage_subclass_return_types() throws Throwable {
        Method method = TestTarget.class.getMethod("futureSubclass");
        configureMethod(method, emptyConfig());

        assertThatThrownBy(() -> aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported asynchronous return type");
    }

    @Test
    void should_reject_async_rate_limiting_inside_an_imperative_transaction() throws Throwable {
        Method method = TestTarget.class.getMethod("future");
        AtomicInteger checks = new AtomicInteger();
        RateLimitCheck<Method> rateLimitCheck = (params, override) -> {
            checks.incrementAndGet();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(
                    RateLimitResult.builder().consumed(true).remainingTokens(1).build()));
        };
        var transactionalAspect = new AsyncRateLimitAspect(null, null, null, List.of(), () -> true);
        configureMethod(transactionalAspect, method, config(List.of(rateLimitCheck), List.of()));

        assertThatThrownBy(() -> transactionalAspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active imperative transaction");
        assertThat(checks).hasValue(0);
        verify(joinPoint, never()).proceed();
    }

    @Test
    void should_reject_mono_created_inside_an_imperative_transaction() throws Throwable {
        Method method = TestTarget.class.getMethod("mono");
        var transactionalAspect = new AsyncRateLimitAspect(null, null, null, List.of(), () -> true);
        when(signature.getMethod()).thenReturn(method);

        assertThatThrownBy(() -> transactionalAspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active imperative transaction");
        verify(joinPoint, never()).proceed();
    }

    @Test
    void should_check_imperative_transaction_when_mono_is_subscribed() throws Throwable {
        Method method = TestTarget.class.getMethod("mono");
        AtomicBoolean transactionActive = new AtomicBoolean();
        var transactionalAspect = new AsyncRateLimitAspect(null, null, null, List.of(), transactionActive::get);
        configureMethod(transactionalAspect, method, emptyConfig());

        Mono<?> result = (Mono<?>) transactionalAspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        verify(joinPoint, never()).proceed();
        transactionActive.set(true);
        assertThatThrownBy(result::block)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active imperative transaction");
        verify(joinPoint, never()).proceed();
    }

    @Test
    void should_wait_for_asynchronous_rate_limit_check_before_invoking_method() throws Throwable {
        Method method = TestTarget.class.getMethod("future");
        CompletableFuture<RateLimitResult> pendingCheck = new CompletableFuture<>();
        RateLimitCheck<Method> rateLimitCheck = (params, override) -> new RateLimitResultWrapper(pendingCheck);
        configureMethod(method, config(List.of(rateLimitCheck), List.of()));
        when(joinPoint.proceed()).thenReturn(CompletableFuture.completedFuture("result"));

        @SuppressWarnings("unchecked")
        CompletableFuture<String> result = (CompletableFuture<String>) aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint);

        verify(joinPoint, never()).proceed();
        pendingCheck.complete(RateLimitResult.builder().consumed(true).remainingTokens(1).build());
        assertThat(result.join()).isEqualTo("result");
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void should_execute_all_async_return_types_without_post_checks_in_dry_run() {
        AtomicInteger checks = new AtomicInteger();
        AtomicInteger postChecks = new AtomicInteger();
        RateLimitCheck<Method> rejected = (params, override) -> {
            checks.incrementAndGet();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(RateLimitResult.rejectedResult()));
        };
        PostRateLimitCheck<Method, Object> postCheck = (params, result, override) -> {
            postChecks.incrementAndGet();
            return new RateLimitResultWrapper(CompletableFuture.completedFuture(RateLimitResult.rejectedResult()));
        };
        var dryRunAspect = new AsyncRateLimitAspect(null, null, null, List.of(), () -> false);
        ReflectionTestUtils.setField(dryRunAspect, "rateLimitConfigResults", Map.of("test", config(List.of(rejected), List.of(postCheck))));
        ReflectionTestUtils.setField(dryRunAspect, "dryRunMethods", Set.of("test"));
        var factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(dryRunAspect);
        TestTarget proxy = factory.getProxy();

        assertThat(proxy.futureWithFallback("input").join()).isEqualTo("target:input");
        assertThat(proxy.mono().block()).isEqualTo("target");
        assertThat(proxy.flux().collectList().block()).containsExactly("target");
        assertThat(checks).hasValue(3);
        assertThat(postChecks).hasValue(0);
    }

    private void configureMethod(Method method, RateLimitService.RateLimitConfigresult<Method, Object> configResult) {
        configureMethod(aspect, method, configResult);
    }

    private void configureMethod(AsyncRateLimitAspect targetAspect,
                                 Method method,
                                 RateLimitService.RateLimitConfigresult<Method, Object> configResult) {
        when(signature.getMethod()).thenReturn(method);
        when(signature.getParameterNames()).thenReturn(new String[0]);
        when(signature.getParameterTypes()).thenReturn(new Class<?>[0]);
        ReflectionTestUtils.setField(targetAspect, "rateLimitConfigResults", Map.of("test", configResult));
    }

    private static RateLimitService.RateLimitConfigresult<Method, Object> emptyConfig() {
        return config(List.of(), List.of());
    }

    private static RateLimitService.RateLimitConfigresult<Method, Object> config(
            List<RateLimitCheck<Method>> rateLimitChecks,
            List<PostRateLimitCheck<Method, Object>> postRateLimitChecks) {
        return RateLimitService.RateLimitConfigresult.<Method, Object>builder()
                .rateLimitChecks(rateLimitChecks)
                .postRateLimitChecks(postRateLimitChecks)
                .build();
    }

    public interface TestTargetContract {
        CompletableFuture<String> futureWithFallback(String value);
    }

    public static class TestTarget implements TestTargetContract {
        @RateLimiting(name = "test")
        public CompletableFuture<String> future() {
            return CompletableFuture.completedFuture("target");
        }

        @RateLimiting(name = "test")
        public Mono<String> mono() {
            return Mono.just("target");
        }

        @RateLimiting(name = "test")
        public Mono<Void> emptyMono() {
            return Mono.empty();
        }

        @RateLimiting(name = "test")
        public Flux<String> flux() {
            return Flux.just("target");
        }

        @RateLimiting(name = "test")
        public CustomCompletableFuture<String> futureSubclass() {
            return new CustomCompletableFuture<>();
        }

        public static class CustomCompletableFuture<T> extends CompletableFuture<T> {
        }

        @RateLimiting(name = "test", fallbackMethodName = "futureFallback")
        @Override
        public CompletableFuture<String> futureWithFallback(String value) {
            return CompletableFuture.completedFuture("target:" + value);
        }

        public CompletableFuture<String> futureFallback(String value) {
            return CompletableFuture.completedFuture("fallback:" + value);
        }
    }
}
