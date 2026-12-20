package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.Bucket4jStartupCheckConfiguration;
import com.giffing.bucket4j.spring.boot.starter.cache.letucce.LettuceBucket4jConfiguration;
import com.giffing.bucket4j.spring.boot.starter.cache.letucce.LettuceCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.webflux.config.Bucket4JAutoConfigurationWebfluxFilter;
import io.lettuce.core.RedisClient;
import io.lettuce.core.codec.ByteArrayCodec;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class WebfluxAutoConfigurationTest {

    @Test
    void should_create_webflux_filter_without_spring_cloud_gateway() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(LettuceBucket4jConfiguration.class.getName(),
                        Bucket4JAutoConfigurationWebfluxFilter.class.getName());
        var client = mock(RedisClient.class, RETURNS_DEEP_STUBS);

        new ReactiveWebApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.springframework.cloud.gateway"))
                .withConfiguration(AutoConfigurations.of(LettuceBucket4jConfiguration.class,
                        Bucket4jStartupCheckConfiguration.class, Bucket4JAutoConfigurationWebfluxFilter.class))
                .withBean(RedisClient.class, () -> client)
                .withPropertyValues("bucket4j.cache-provider=redis-lettuce",
                        "bucket4j.filters[0].id=test",
                        "bucket4j.filters[0].cache-name=buckets",
                        "bucket4j.filters[0].filter-method=webflux",
                        "bucket4j.filters[0].url=/hello.*",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
                        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AsyncCacheResolver.class);
                    assertThat(context.getBean(AsyncCacheResolver.class)).isInstanceOf(LettuceCacheResolver.class);
                    assertThat(context).hasSingleBean(WebfluxRateLimiterFilterFactory.class);
                    assertThat(context).hasSingleBean(WebfluxRateLimitFilter.class);
                    verify(client).connect(ByteArrayCodec.INSTANCE);
                });
    }
}
