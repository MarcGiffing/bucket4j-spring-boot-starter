package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.Bucket4jStartupCheckConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.servlet.config.Bucket4JAutoConfigurationServletFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import redis.clients.jedis.RedisClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class JedisBucket4jConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JedisBucket4jConfiguration.class))
            .withBean(Bucket4JBootProperties.class)
            .withPropertyValues("bucket4j.cache-provider=redis-jedis",
                    "bucket4j.filters[0].id=test",
                    "bucket4j.filters[0].filter-method=servlet");

    @Test
    void should_report_missing_redis_client() {
        contextRunner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("redis.clients.jedis.RedisClient");
        });
    }

    @Test
    void should_report_missing_redis_client_for_servlet_path_predicate() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JedisBucket4jConfiguration.class,
                        Bucket4jStartupCheckConfiguration.class, Bucket4JAutoConfigurationServletFilter.class))
                .withPropertyValues("bucket4j.cache-provider=redis-jedis",
                        "bucket4j.filters[0].id=test",
                        "bucket4j.filters[0].cache-name=test",
                        "bucket4j.filters[0].filter-method=servlet",
                        "bucket4j.filters[0].rate-limits[0].skip-predicates[0].name=PATH=/test",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("redis.clients.jedis.RedisClient")
                            .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class);
                });
    }

    @Test
    void should_create_resolver_when_redis_client_is_available() {
        contextRunner.withBean(RedisClient.class, () -> mock(RedisClient.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(SyncCacheResolver.class);
                    assertThat(context.getBean(SyncCacheResolver.class)).isInstanceOf(JedisCacheResolver.class);
                });
    }

    @Test
    void should_not_activate_for_another_provider_or_when_disabled() {
        contextRunner.withPropertyValues("bucket4j.cache-provider=caffeine")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
        contextRunner.withPropertyValues("bucket4j.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
    }

    @Test
    void should_not_activate_for_an_async_filter() {
        contextRunner.withPropertyValues("bucket4j.filters[0].filter-method=webflux")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
    }
}
