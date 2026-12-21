package com.giffing.bucket4j.spring.boot.starter.aop.aspect;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.PostRateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RateLimitAspectTest {

    @Test
    void should_fail_fast_when_async_method_has_no_async_aspect() throws Throwable {
        var applicationContext = mock(ApplicationContext.class);
        when(applicationContext.containsBean("asyncRateLimitAspect")).thenReturn(false);
        var joinPoint = interfaceMethodJoinPoint();
        var aspect = new RateLimitAspect(null, null, mock(SyncCacheResolver.class), List.of(), applicationContext);

        assertThatThrownBy(() -> aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("requires starter-async-aop and an AsyncCacheResolver");
        verify(joinPoint, never()).proceed();
    }

    @Test
    void should_bypass_async_method_when_async_aspect_is_installed() throws Throwable {
        var applicationContext = mock(ApplicationContext.class);
        when(applicationContext.containsBean("asyncRateLimitAspect")).thenReturn(true);
        var joinPoint = interfaceMethodJoinPoint();
        var result = CompletableFuture.completedFuture("result");
        when(joinPoint.proceed()).thenReturn(result);
        var aspect = new RateLimitAspect(null, null, mock(SyncCacheResolver.class), List.of(), applicationContext);

        assertThat(aspect.processMethodsAnnotatedWithRateLimitAnnotation(joinPoint)).isSameAs(result);
        verify(joinPoint).proceed();
    }

    @Test
    void should_fail_fast_for_implementation_annotation_invoked_through_a_jdk_proxy() {
        var applicationContext = mock(ApplicationContext.class);
        when(applicationContext.containsBean("asyncRateLimitAspect")).thenReturn(false);
        var aspect = new RateLimitAspect(null, null, mock(SyncCacheResolver.class), List.of(), applicationContext);
        var proxyFactory = new AspectJProxyFactory(new AsyncService());
        proxyFactory.setInterfaces(AsyncServiceContract.class);
        proxyFactory.addAspect(aspect);
        AsyncServiceContract proxy = (AsyncServiceContract) proxyFactory.getProxy();

        assertThatThrownBy(proxy::call)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("requires starter-async-aop and an AsyncCacheResolver");
    }

    @Test
    void should_execute_method_and_post_check_instead_of_fallback_in_dry_run() {
        RateLimitCheck<Method> check = (params, override) -> new RateLimitResultWrapper(RateLimitResult.rejectedResult());
        @SuppressWarnings("unchecked")
        PostRateLimitCheck<Method, Object> postCheck = mock(PostRateLimitCheck.class);
        var config = RateLimitService.RateLimitConfigresult.<Method, Object>builder()
                .rateLimitChecks(List.of(check)).postRateLimitChecks(List.of(postCheck)).build();
        var aspect = new RateLimitAspect(null, null, mock(SyncCacheResolver.class), List.of(), mock(ApplicationContext.class));
        ReflectionTestUtils.setField(aspect, "rateLimitConfigResults", Map.of("test", config));
        ReflectionTestUtils.setField(aspect, "dryRunMethods", Set.of("test"));
        var factory = new AspectJProxyFactory(new SyncService());
        factory.addAspect(aspect);
        SyncService proxy = factory.getProxy();

        assertThat(proxy.call()).isEqualTo("result");
        verify(postCheck).rateLimit(any(), eq("result"), any());
    }

    private static ProceedingJoinPoint interfaceMethodJoinPoint() throws NoSuchMethodException {
        var joinPoint = mock(ProceedingJoinPoint.class);
        var signature = mock(MethodSignature.class);
        Method interfaceMethod = AsyncServiceContract.class.getMethod("call");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(interfaceMethod);
        when(joinPoint.getTarget()).thenReturn(new AsyncService());
        return joinPoint;
    }

    interface AsyncServiceContract {
        CompletableFuture<String> call();
    }

    static class AsyncService implements AsyncServiceContract {
        @Override
        @RateLimiting(name = "test")
        public CompletableFuture<String> call() {
            return CompletableFuture.completedFuture("result");
        }
    }

    static class SyncService {
        @RateLimiting(name = "test", fallbackMethodName = "fallback")
        public String call() {
            return "result";
        }

        public String fallback() {
            return "fallback";
        }
    }
}
