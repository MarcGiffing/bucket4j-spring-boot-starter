package com.giffing.bucket4j.spring.boot.starter.examples.caffeine;

import com.giffing.bucket4j.spring.boot.starter.aop.aspect.RateLimitAspect;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;
import com.giffing.bucket4j.spring.boot.starter.context.properties.*;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ConsumeRequest;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.service.ExpressionService;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NamedPolicyMethodTest {

    @Test
    void selects_policy_using_method_arguments() {
        var properties = new Bucket4JBootProperties();
        properties.setPolicies(Map.of("free", policy(2), "pro", policy(10)));
        var method = new MethodProperties();
        method.setName("tiered");
        method.setCacheName("buckets");
        method.setRateLimit(RateLimit.builder().cacheKey("#user").policyExpression("#tier").build());
        properties.setMethods(List.of(method));

        var service = new RateLimitService(new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory()));
        service.setNamedPolicies(properties.getPolicies());
        var cache = mock(ProxyManagerWrapper.class);
        when(cache.tryConsumeAndReturnRemaining(any())).thenReturn(new RateLimitResultWrapper(RateLimitResult.builder()
                .consumed(true).remainingTokens(1).build()));
        var resolver = mock(SyncCacheResolver.class);
        when(resolver.resolve(eq("buckets"), any())).thenReturn(cache);
        var aspect = new RateLimitAspect(service, properties, resolver, List.of(), mock(ApplicationContext.class));
        aspect.init();
        var factory = new AspectJProxyFactory(new TieredService());
        factory.addAspect(aspect);
        TieredService proxy = factory.getProxy();

        assertThat(proxy.call("alice", "free")).isEqualTo("ok");
        assertThat(proxy.call("alice", "pro")).isEqualTo("ok");
        var requests = ArgumentCaptor.forClass(ConsumeRequest.class);
        verify(cache, times(2)).tryConsumeAndReturnRemaining(requests.capture());
        assertThat(requests.getAllValues()).extracting(ConsumeRequest::key)
                .containsExactly("call-alice:policy:4:free:1", "call-alice:policy:3:pro:1");
        assertThat(requests.getAllValues()).extracting(r -> r.bucket().configuration().getBandwidths()[0].getCapacity())
                .containsExactly(2L, 10L);
    }

    private static NamedPolicy policy(long capacity) {
        var policy = new NamedPolicy();
        policy.setBandwidths(List.of(BandWidth.builder().capacity(capacity).time(1).unit(ChronoUnit.MINUTES).build()));
        return policy;
    }

    static class TieredService {
        @RateLimiting(name = "tiered")
        public String call(String user, String tier) {
            return "ok";
        }
    }
}
