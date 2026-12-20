package com.giffing.bucket4j.spring.boot.starter.cache.letucce;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class LettuceBucket4jConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class, LettuceBucket4jConfiguration.class))
            .withPropertyValues("bucket4j.cache-provider=redis-lettuce",
                    "bucket4j.filters[0].id=test",
                    "bucket4j.filters[0].filter-method=webflux");

    @Test
    void should_reuse_spring_data_client_with_configured_connection() {
        runner.withPropertyValues("spring.data.redis.host=example.test", "spring.data.redis.port=6381",
                        "spring.data.redis.database=2")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(AsyncCacheResolver.class);
                    var factory = context.getBean(LettuceConnectionFactory.class);
                    assertThat(factory.getHostName()).isEqualTo("example.test");
                    assertThat(factory.getPort()).isEqualTo(6381);
                    assertThat(factory.getDatabase()).isEqualTo(2);
                    assertThat(context.getBean(RedisClient.class)).isSameAs(factory.getRequiredNativeClient());
                });
    }

    @Test
    void should_keep_custom_client_and_resolver() {
        var client = mock(RedisClient.class);
        var resolver = mock(AsyncCacheResolver.class);
        runner.withBean(RedisClient.class, () -> client)
                .withBean(AsyncCacheResolver.class, () -> resolver)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(RedisClient.class);
                    assertThat(context.getBean(RedisClient.class)).isSameAs(client);
                    assertThat(context.getBean(AsyncCacheResolver.class)).isSameAs(resolver);
                });
    }

    @Test
    void should_allow_custom_resolver_without_a_client() {
        var resolver = mock(AsyncCacheResolver.class);
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.springframework.data.redis"))
                .withConfiguration(AutoConfigurations.of(LettuceBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=redis-lettuce",
                        "bucket4j.filters[0].id=test", "bucket4j.filters[0].filter-method=webflux")
                .withBean(AsyncCacheResolver.class, () -> resolver)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(AsyncCacheResolver.class));
    }

    @Test
    void should_report_missing_client_without_spring_data() {
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.springframework.data.redis"))
                .withConfiguration(AutoConfigurations.of(LettuceBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=redis-lettuce",
                        "bucket4j.filters[0].id=test", "bucket4j.filters[0].filter-method=webflux")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("io.lettuce.core.RedisClient"));
    }

    @Test
    void should_reject_cluster_connection() {
        runner.withPropertyValues("spring.data.redis.cluster.nodes=localhost:6379")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Bucket4j Lettuce requires"));
    }

    @Test
    void should_not_activate_for_another_provider_or_when_disabled() {
        runner.withPropertyValues("bucket4j.cache-provider=caffeine")
                .run(context -> assertThat(context).doesNotHaveBean(AsyncCacheResolver.class));
        runner.withPropertyValues("bucket4j.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(AsyncCacheResolver.class));
    }
}
