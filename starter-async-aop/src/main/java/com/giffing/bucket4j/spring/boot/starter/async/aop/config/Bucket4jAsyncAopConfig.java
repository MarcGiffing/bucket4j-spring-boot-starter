package com.giffing.bucket4j.spring.boot.starter.async.aop.config;

import com.giffing.bucket4j.spring.boot.starter.async.aop.aspect.AsyncRateLimitAspect;
import com.giffing.bucket4j.spring.boot.starter.async.aop.aspect.ImperativeTransactionState;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.actuator.SpringBootActuatorConfig;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnBucket4jEnabled;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.service.ServiceConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@AutoConfiguration(afterName = {
        "com.giffing.bucket4j.spring.boot.starter.cache.caffeine.CaffeineBucket4jConfiguration",
        "com.giffing.bucket4j.spring.boot.starter.cache.hazelcast.HazelcastReactiveBucket4jCacheConfiguration",
        "com.giffing.bucket4j.spring.boot.starter.cache.letucce.LettuceBucket4jConfiguration",
        "com.giffing.bucket4j.spring.boot.starter.cache.redisson.RedissonBucket4jConfiguration",
        "com.giffing.bucket4j.spring.boot.starter.cache.ignite.IgniteBucket4jCacheConfiguration",
        "com.giffing.bucket4j.spring.boot.starter.cache.infinispan.InfinispanBucket4jCacheConfiguration"
})
@ConditionalOnBucket4jEnabled
@ConditionalOnClass({Aspect.class, CompletableFuture.class, Mono.class, Flux.class})
@ConditionalOnBean(AsyncCacheResolver.class)
@EnableConfigurationProperties(Bucket4JBootProperties.class)
@Import({ServiceConfiguration.class, SpringBootActuatorConfig.class})
public class Bucket4jAsyncAopConfig {

    @Bean
    AsyncRateLimitAspect asyncRateLimitAspect(RateLimitService rateLimitService,
                                             Bucket4JBootProperties bucket4JBootProperties,
                                             AsyncCacheResolver asyncCacheResolver,
                                             List<MetricHandler> metricHandlers,
                                             ObjectProvider<ImperativeTransactionState> transactionStateProvider) {
        return new AsyncRateLimitAspect(rateLimitService, bucket4JBootProperties, asyncCacheResolver, metricHandlers,
                transactionStateProvider.getIfAvailable(() -> () -> false));
    }

    @Bean
    @ConditionalOnClass(name = "org.springframework.transaction.support.TransactionSynchronizationManager")
    ImperativeTransactionState imperativeTransactionState() {
        return org.springframework.transaction.support.TransactionSynchronizationManager::isActualTransactionActive;
    }
}
