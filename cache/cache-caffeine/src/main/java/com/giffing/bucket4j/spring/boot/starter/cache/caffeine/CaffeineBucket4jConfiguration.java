package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.*;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureOrder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

@AutoConfiguration
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnBucket4jEnabled
@ConditionalOnCache("caffeine")
@EnableConfigurationProperties(Bucket4JBootProperties.class)
public class CaffeineBucket4jConfiguration {

    @Bean
    CaffeineCacheResolver.ProxyManagers caffeineProxyManagers() {
        return new CaffeineCacheResolver.ProxyManagers();
    }

    @Bean
    @ConditionalOnSynchronousPropertyCondition
    @ConditionalOnMissingBean(SyncCacheResolver.class)
    SyncCacheResolver caffeineSyncCacheResolver(CaffeineCacheResolver.ProxyManagers proxyManagers) {
        return new CaffeineCacheResolver.Synchronous(proxyManagers);
    }

    @Bean
    @ConditionalOnAsynchronousPropertyCondition
    @ConditionalOnMissingBean(AsyncCacheResolver.class)
    AsyncCacheResolver caffeineAsyncCacheResolver(CaffeineCacheResolver.ProxyManagers proxyManagers) {
        return new CaffeineCacheResolver.Asynchronous(proxyManagers);
    }

    @Bean
    @ConditionalOnMissingBean(CacheManager.class)
    @ConditionalOnFilterConfigCacheEnabled
    CacheManager<String, Bucket4JConfiguration> caffeineConfigCacheManager(
            ApplicationEventPublisher eventPublisher, CaffeineCacheResolver.ProxyManagers proxyManagers,
            Bucket4JBootProperties properties) {
        return new CaffeineConfigCacheManager(eventPublisher, proxyManagers, properties);
    }
}
