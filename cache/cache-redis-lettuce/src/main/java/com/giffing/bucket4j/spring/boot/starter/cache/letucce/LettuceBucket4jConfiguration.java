package com.giffing.bucket4j.spring.boot.starter.cache.letucce;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnAsynchronousPropertyCondition;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnBucket4jEnabled;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnCache;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnFilterConfigCacheEnabled;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureOrder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

@AutoConfiguration(afterName = "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration")
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnBucket4jEnabled
@ConditionalOnAsynchronousPropertyCondition
@ConditionalOnClass(LettuceBasedProxyManager.class)
@ConditionalOnCache("redis-lettuce")
public class LettuceBucket4jConfiguration {

    @Bean
    @ConditionalOnMissingBean(AsyncCacheResolver.class)
    public AsyncCacheResolver bucket4RedisResolver(RedisClient redisClient) {
        return new LettuceCacheResolver(redisClient);
    }

    @Bean
    @ConditionalOnMissingBean(CacheManager.class)
    @ConditionalOnFilterConfigCacheEnabled
    public CacheManager<String, Bucket4JConfiguration> configCacheManager(RedisClient redisClient, Bucket4JBootProperties properties) {
        return new LettuceCacheManager<>(redisClient, properties.getFilterConfigurationCache().getName(), Bucket4JConfiguration.class);
    }

    @Bean
    @ConditionalOnFilterConfigCacheEnabled
    public LettuceCacheListener<String, Bucket4JConfiguration> configCacheListener(RedisClient redisClient, Bucket4JBootProperties properties, ApplicationEventPublisher eventPublisher) {
        return new LettuceCacheListener<>(redisClient, properties.getFilterConfigurationCache().getName(), String.class, Bucket4JConfiguration.class, eventPublisher);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(LettuceConnectionFactory.class)
    @ConditionalOnBean(LettuceConnectionFactory.class)
    static class SpringDataLettuceConfiguration {

        @Bean(destroyMethod = "")
        @ConditionalOnMissingBean(RedisClient.class)
        RedisClient bucket4jLettuceClient(LettuceConnectionFactory factory) {
            if (factory.getStandaloneConfiguration() == null && factory.getSocketConfiguration() == null
                    && factory.getSentinelConfiguration() == null) {
                throw new IllegalStateException("Bucket4j Lettuce requires a standalone, socket, or sentinel Redis connection; provide a RedisClient bean for other configurations");
            }
            if (factory.getRequiredNativeClient() instanceof RedisClient client) {
                return client;
            }
            throw new IllegalStateException("Bucket4j Lettuce requires a standalone RedisClient; Redis Cluster is not supported");
        }
    }
}
