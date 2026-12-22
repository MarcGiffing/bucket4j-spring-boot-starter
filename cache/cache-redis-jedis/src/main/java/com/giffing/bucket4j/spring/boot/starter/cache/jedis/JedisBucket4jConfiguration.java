package com.giffing.bucket4j.spring.boot.starter.cache.jedis;


import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnBucket4jEnabled;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnCache;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnFilterConfigCacheEnabled;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnSynchronousPropertyCondition;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import io.github.bucket4j.redis.jedis.Bucket4jJedis;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureOrder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.connection.jedis.JedisConnectionFactory;
import redis.clients.jedis.RedisClient;

@AutoConfiguration(afterName = "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration")
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnBucket4jEnabled
@ConditionalOnSynchronousPropertyCondition
@ConditionalOnClass({Bucket4jJedis.class, RedisClient.class})
@ConditionalOnCache("redis-jedis")
public class JedisBucket4jConfiguration {

    @Bean
    @ConditionalOnMissingBean(SyncCacheResolver.class)
    public SyncCacheResolver bucket4RedisResolver(RedisClient redisClient) {
        return new JedisCacheResolver(redisClient);
    }

    @Bean
    @ConditionalOnMissingBean(CacheManager.class)
    @ConditionalOnFilterConfigCacheEnabled
    public CacheManager<String, Bucket4JConfiguration> configCacheManager(RedisClient redisClient, Bucket4JBootProperties properties) {
        return new JedisCacheManager<>(redisClient, properties.getFilterConfigurationCache().getName(), Bucket4JConfiguration.class);
    }

    @Bean
    @ConditionalOnFilterConfigCacheEnabled
    public JedisCacheListener<String, Bucket4JConfiguration> configCacheListener(RedisClient redisClient, Bucket4JBootProperties properties, ApplicationEventPublisher eventPublisher) {
        return new JedisCacheListener<>(redisClient, properties.getFilterConfigurationCache().getName(), String.class, Bucket4JConfiguration.class, eventPublisher);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(JedisConnectionFactory.class)
    @ConditionalOnBean(JedisConnectionFactory.class)
    static class SpringDataJedisConfiguration {

        @Bean(destroyMethod = "")
        @ConditionalOnMissingBean(RedisClient.class)
        RedisClient bucket4jJedisClient(JedisConnectionFactory factory) {
            if (!factory.isUseUnifiedJedis() || factory.isRedisClusterAware()) {
                throw new IllegalStateException("Bucket4j Jedis requires a standalone RedisClient; configure a standalone Spring Data Redis connection or provide a RedisClient bean");
            }
            try (var connection = factory.getConnection()) {
                if (connection.getNativeConnection() instanceof RedisClient client) {
                    return client;
                }
            }
            throw new IllegalStateException("Bucket4j Jedis requires a standalone RedisClient; provide a RedisClient bean for other configurations");
        }
    }
}
