package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.jedis.JedisConnectionFactory;
import redis.clients.jedis.RedisClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JedisSpringDataConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class, JedisBucket4jConfiguration.class))
            .withPropertyValues("spring.data.redis.client-type=jedis", "bucket4j.cache-provider=redis-jedis",
                    "bucket4j.filters[0].id=test", "bucket4j.filters[0].filter-method=servlet");

    @Test
    void should_reuse_spring_data_client_with_configured_connection() {
        runner.withPropertyValues("spring.data.redis.host=example.test", "spring.data.redis.port=6381",
                        "spring.data.redis.database=2")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SyncCacheResolver.class);
                    var factory = context.getBean(JedisConnectionFactory.class);
                    assertThat(factory.getHostName()).isEqualTo("example.test");
                    assertThat(factory.getPort()).isEqualTo(6381);
                    assertThat(factory.getDatabase()).isEqualTo(2);
                    try (var connection = factory.getConnection()) {
                        assertThat(context.getBean(RedisClient.class)).isSameAs(connection.getNativeConnection());
                    }
                });
    }

    @Test
    void should_keep_custom_client_and_resolver() {
        var client = mock(RedisClient.class);
        var resolver = mock(SyncCacheResolver.class);
        runner.withBean(RedisClient.class, () -> client)
                .withBean(SyncCacheResolver.class, () -> resolver)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(RedisClient.class);
                    assertThat(context.getBean(RedisClient.class)).isSameAs(client);
                    assertThat(context.getBean(SyncCacheResolver.class)).isSameAs(resolver);
                });
    }

    @Test
    void should_allow_custom_resolver_without_a_client() {
        var resolver = mock(SyncCacheResolver.class);
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.springframework.data.redis"))
                .withConfiguration(AutoConfigurations.of(JedisBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=redis-jedis",
                        "bucket4j.filters[0].id=test", "bucket4j.filters[0].filter-method=servlet")
                .withBean(SyncCacheResolver.class, () -> resolver)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(SyncCacheResolver.class));
    }

    @Test
    void should_report_missing_client_without_spring_data() {
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.springframework.data.redis"))
                .withConfiguration(AutoConfigurations.of(JedisBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=redis-jedis",
                        "bucket4j.filters[0].id=test", "bucket4j.filters[0].filter-method=servlet")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("redis.clients.jedis.RedisClient"));
    }

    @Test
    void should_reject_cluster_connection() {
        var factory = mock(JedisConnectionFactory.class);
        when(factory.isUseUnifiedJedis()).thenReturn(true);
        when(factory.isRedisClusterAware()).thenReturn(true);
        runner.withBean(JedisConnectionFactory.class, () -> factory)
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Bucket4j Jedis requires"));
    }

    @Test
    void should_not_activate_for_another_provider_or_when_disabled() {
        runner.withPropertyValues("bucket4j.cache-provider=caffeine")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
        runner.withPropertyValues("bucket4j.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
    }
}
