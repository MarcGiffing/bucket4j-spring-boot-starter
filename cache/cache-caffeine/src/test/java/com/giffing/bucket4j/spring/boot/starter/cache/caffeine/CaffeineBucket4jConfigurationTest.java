package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CaffeineBucket4jConfigurationTest {

    private final ApplicationContextRunner contextRunner = withFilter(withFilter(new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CaffeineBucket4jConfiguration.class)), 0, "servlet"), 1, "webflux");

    @Test
    void should_register_autoconfiguration_and_create_resolvers() {
        assertThat(ImportCandidates.load(org.springframework.boot.autoconfigure.AutoConfiguration.class,
                getClass().getClassLoader())).contains(CaffeineBucket4jConfiguration.class.getName());
        contextRunner.withPropertyValues("bucket4j.cache-provider=caffeine")
                .run(context -> {
                    assertThat(context).hasSingleBean(SyncCacheResolver.class);
                    assertThat(context).hasSingleBean(AsyncCacheResolver.class);
                    assertThat(context).doesNotHaveBean(CacheManager.class);
                });
    }

    @Test
    void should_create_config_cache_only_when_enabled() {
        contextRunner.withPropertyValues("bucket4j.cache-provider=caffeine",
                        "bucket4j.filter-configuration-cache.enabled=true",
                        "bucket4j.filter-configuration-cache.name=customConfigCache")
                .run(context -> {
                    assertThat(context).hasSingleBean(CacheManager.class);
                    assertThat(context.getBean(Bucket4JBootProperties.class).getFilterConfigurationCache().getName())
                            .isEqualTo("customConfigCache");
                });
    }

    @Test
    void should_create_only_the_resolver_required_by_the_configured_processing_model() {
        withFilter(new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CaffeineBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=caffeine"), 0, "servlet")
                .run(context -> {
                    assertThat(context).hasSingleBean(SyncCacheResolver.class);
                    assertThat(context).doesNotHaveBean(AsyncCacheResolver.class);
                });
        withFilter(new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CaffeineBucket4jConfiguration.class))
                .withPropertyValues("bucket4j.cache-provider=caffeine"), 0, "webflux")
                .run(context -> {
                    assertThat(context).hasSingleBean(AsyncCacheResolver.class);
                    assertThat(context).doesNotHaveBean(SyncCacheResolver.class);
                });
    }

    @Test
    void should_not_activate_for_another_cache_or_when_disabled() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(SyncCacheResolver.class);
            assertThat(context).doesNotHaveBean(AsyncCacheResolver.class);
        });
        contextRunner.withPropertyValues("bucket4j.cache-provider=jcache")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
        contextRunner.withPropertyValues("bucket4j.cache-provider=caffeine", "bucket4j.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(SyncCacheResolver.class));
    }

    @Test
    void should_fail_when_legacy_cache_property_is_set() {
        contextRunner.withPropertyValues("bucket4j.cache-to-use=caffeine")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("bucket4j.cache-to-use")
                            .hasStackTraceContaining("bucket4j.cache-provider");
                });
    }

    @Test
    void should_fail_when_legacy_filter_config_cache_properties_are_set() {
        contextRunner.withPropertyValues("bucket4j.filter-config-caching-enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("bucket4j.filter-config-caching-enabled")
                            .hasStackTraceContaining("bucket4j.filter-configuration-cache.enabled");
                });
        contextRunner.withPropertyValues("bucket4j.filter-config-cache-name=filterConfigCache")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("bucket4j.filter-config-cache-name")
                            .hasStackTraceContaining("bucket4j.filter-configuration-cache.name");
                });
    }

    @Test
    void should_not_replace_custom_resolvers() {
        var sync = mock(SyncCacheResolver.class);
        var async = mock(AsyncCacheResolver.class);
        contextRunner.withPropertyValues("bucket4j.cache-provider=caffeine")
                .withBean(SyncCacheResolver.class, () -> sync)
                .withBean(AsyncCacheResolver.class, () -> async)
                .run(context -> {
                    assertThat(context).hasSingleBean(SyncCacheResolver.class);
                    assertThat(context.getBean(SyncCacheResolver.class)).isSameAs(sync);
                    assertThat(context.getBean(AsyncCacheResolver.class)).isSameAs(async);
                });
    }

    @Test
    void should_allow_custom_resolvers_without_a_cache_provider() {
        var sync = mock(SyncCacheResolver.class);
        var async = mock(AsyncCacheResolver.class);
        contextRunner.withBean(SyncCacheResolver.class, () -> sync)
                .withBean(AsyncCacheResolver.class, () -> async)
                .run(context -> {
                    assertThat(context.getBean(SyncCacheResolver.class)).isSameAs(sync);
                    assertThat(context.getBean(AsyncCacheResolver.class)).isSameAs(async);
                    assertThat(context).doesNotHaveBean(CaffeineCacheResolver.ProxyManagers.class);
                });
    }

    private static ApplicationContextRunner withFilter(ApplicationContextRunner runner, int index, String method) {
        var prefix = "bucket4j.filters[" + index + "].";
        return runner.withPropertyValues(prefix + "id=filter" + index, prefix + "filter-method=" + method,
                prefix + "rate-limits[0].bandwidths[0].capacity=1",
                prefix + "rate-limits[0].bandwidths[0].time=1",
                prefix + "rate-limits[0].bandwidths[0].unit=minutes");
    }
}
