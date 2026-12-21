package com.giffing.bucket4j.spring.boot.starter.examples.caffeine;

import com.giffing.bucket4j.spring.boot.starter.aop.aspect.RateLimitAspect;
import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.MethodProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AopResultCompatibilityTest {

    @Test
    void should_stop_method_when_synchronous_result_is_denied() throws Throwable {
        var fixture = fixture(new RateLimitResultWrapper(denied()), List.of());
        assertThatThrownBy(() -> fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isInstanceOf(RateLimitException.class);
        verify(fixture.joinPoint(), never()).proceed();
    }

    @Test
    void should_continue_method_when_configured_for_dry_run() throws Throwable {
        var fixture = fixture(new RateLimitResultWrapper(denied()), List.of(), true);
        assertThat(fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isEqualTo("executed");
        verify(fixture.joinPoint()).proceed();
    }

    @Test
    void should_fail_before_method_when_result_is_asynchronous() throws Throwable {
        var fixture = fixture(new RateLimitResultWrapper(CompletableFuture.completedFuture(denied())), List.of());
        assertThatThrownBy(() -> fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Expected a synchronous").hasMessageContaining("asynchronous");
        verify(fixture.joinPoint(), never()).proceed();
    }

    @Test
    void should_continue_method_when_check_is_skipped() throws Throwable {
        var fixture = fixture(null, List.of());
        assertThat(fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isEqualTo("executed");
        verify(fixture.joinPoint()).proceed();
    }

    @Test
    void should_fail_after_method_when_post_check_is_asynchronous() throws Throwable {
        PostRateLimitCheck<Method, Object> post = (params, response, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(denied()));
        var fixture = fixture(null, List.of(post));
        assertThatThrownBy(() -> fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Expected a synchronous").hasMessageContaining("asynchronous");
        verify(fixture.joinPoint()).proceed();
    }

    @Test
    void should_complete_method_when_post_check_is_synchronous() throws Throwable {
        PostRateLimitCheck<Method, Object> post = (params, response, override) -> new RateLimitResultWrapper(denied());
        var fixture = fixture(null, List.of(post));
        assertThat(fixture.aspect().processMethodsAnnotatedWithRateLimitAnnotation(fixture.joinPoint()))
                .isEqualTo("executed");
        verify(fixture.joinPoint()).proceed();
    }

    private static Fixture fixture(RateLimitResultWrapper result, List<PostRateLimitCheck<Method, Object>> postChecks)
            throws Throwable {
        return fixture(result, postChecks, false);
    }

    private static Fixture fixture(RateLimitResultWrapper result, List<PostRateLimitCheck<Method, Object>> postChecks,
                                   boolean dryRun) throws Throwable {
        var service = mock(RateLimitService.class);
        var resolver = mock(SyncCacheResolver.class);
        when(resolver.resolve(eq("buckets"), any())).thenReturn(mock(ProxyManagerWrapper.class));
        RateLimitCheck<Method> check = (params, override) -> result;
        var checks = RateLimitService.RateLimitConfigresult.<Method, Object>builder()
                .rateLimitChecks(List.of(check))
                .postRateLimitChecks(postChecks)
                .build();
        when(service.<Method, Object>configureRateLimit(any())).thenReturn(checks);
        var methodProperties = new MethodProperties();
        methodProperties.setName("test");
        methodProperties.setCacheName("buckets");
        methodProperties.setRateLimit(new RateLimit());
        methodProperties.setDryRun(dryRun);
        var properties = new Bucket4JBootProperties();
        properties.setMethods(List.of(methodProperties));
        var applicationContext = mock(ApplicationContext.class);
        when(applicationContext.containsBean("asyncRateLimitAspect")).thenReturn(false);
        var aspect = new RateLimitAspect(service, properties, resolver, List.of(), applicationContext);
        aspect.init();

        var joinPoint = mock(ProceedingJoinPoint.class);
        var signature = mock(MethodSignature.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(new AnnotatedService());
        when(joinPoint.getArgs()).thenReturn(new Object[0]);
        when(signature.getMethod()).thenReturn(AnnotatedService.class.getMethod("invoke"));
        when(signature.getParameterNames()).thenReturn(new String[0]);
        lenient().when(joinPoint.proceed()).thenReturn("executed");
        return new Fixture(aspect, joinPoint);
    }

    private static RateLimitResult denied() {
        return RateLimitResult.builder().consumed(false).build();
    }

    private record Fixture(RateLimitAspect aspect, ProceedingJoinPoint joinPoint) {}

    public static class AnnotatedService {
        @RateLimiting(name = "test")
        public String invoke() {
            return "executed";
        }
    }
}
