package com.giffing.bucket4j.spring.boot.starter.core;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicate;
import com.giffing.bucket4j.spring.boot.starter.context.PostRateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FilterConfigurationSupportTest {

    @Test
    void should_apply_defaults_without_overwriting_explicit_values() {
        var service = mock(RateLimitService.class);
        var support = new FilterConfigurationSupport<Object, Object>(service, null, List.of(), Map.of());
        var properties = new Bucket4JBootProperties();
        var filter = new Bucket4JConfiguration();
        filter.setHttpContentType("text/plain");
        filter.setHttpStatusCode(HttpStatus.FORBIDDEN);

        support.setDefaults(properties, filter);

        assertThat(filter.getHttpContentType()).isEqualTo("text/plain");
        assertThat(filter.getHttpStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(filter.getHttpResponseBody()).isEqualTo(properties.getDefaultHttpResponseBody());
        verify(service).addDefaultMetricTags(properties, filter);
    }

    @Test
    void should_inherit_and_override_problem_detail_setting() {
        var service = mock(RateLimitService.class);
        var support = new FilterConfigurationSupport<Object, Object>(service, null, List.of(), Map.of());
        when(service.<Object, Object>configureRateLimit(any())).thenReturn(
                RateLimitService.RateLimitConfigresult.<Object, Object>builder()
                        .rateLimitChecks(List.of()).postRateLimitChecks(List.of()).build());
        var properties = new Bucket4JBootProperties();
        properties.setDefaultProblemDetail(true);
        var filter = new Bucket4JConfiguration();
        support.setDefaults(properties, filter);
        assertThat(support.buildFilterConfig(filter, mock(ProxyManagerWrapper.class)).isProblemDetail()).isTrue();

        var override = new Bucket4JConfiguration();
        override.setProblemDetail(false);
        support.setDefaults(properties, override);
        assertThat(support.buildFilterConfig(override, mock(ProxyManagerWrapper.class)).isProblemDetail()).isFalse();
    }

    @Test
    void should_build_filter_configuration_with_generated_checks() {
        var service = mock(RateLimitService.class);
        var support = new FilterConfigurationSupport<Object, Object>(service, null, List.of(), Map.of());
        var filter = new Bucket4JConfiguration();
        filter.setUrl(" /api/.* ");
        filter.setDryRun(true);
        filter.setHttpContentType("text/plain");
        filter.setHttpStatusCode(HttpStatus.FORBIDDEN);
        RateLimitCheck<Object> check = (params, override) -> null;
        PostRateLimitCheck<Object, Object> postCheck = (params, response, override) -> null;
        when(service.<Object, Object>configureRateLimit(any())).thenReturn(
                RateLimitService.RateLimitConfigresult.<Object, Object>builder()
                        .rateLimitChecks(List.of(check))
                        .postRateLimitChecks(List.of(postCheck))
                        .build());

        var result = support.buildFilterConfig(filter, mock(ProxyManagerWrapper.class));

        assertThat(result.getUrl()).isEqualTo("/api/.*");
        assertThat(result.isDryRun()).isTrue();
        assertThat(result.getHttpContentType()).isEqualTo("text/plain");
        assertThat(result.getHttpStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(result.getMetrics()).isSameAs(filter.getMetrics());
        assertThat(result.getRateLimitChecks()).containsExactly(check);
        assertThat(result.getPostRateLimitChecks()).containsExactly(postCheck);
    }

    @Test
    void should_resolve_header_style_from_filter_or_global_properties() {
        var service = mock(RateLimitService.class);
        var support = new FilterConfigurationSupport<Object, Object>(service, null, List.of(), Map.of());
        when(service.<Object, Object>configureRateLimit(any())).thenReturn(
                RateLimitService.RateLimitConfigresult.<Object, Object>builder()
                        .rateLimitChecks(List.of())
                        .postRateLimitChecks(List.of())
                        .build());
        var properties = new Bucket4JBootProperties();
        properties.setHeaderStyle(RateLimitHeaderStyle.IETF);
        var filter = new Bucket4JConfiguration();

        assertThat(support.buildFilterConfig(filter, mock(ProxyManagerWrapper.class), properties.getOnCacheError(), properties.getHeaderStyle()).getHeaderStyle())
                .isEqualTo(RateLimitHeaderStyle.IETF);

        filter.setHeaderStyle(RateLimitHeaderStyle.BOTH);
        assertThat(support.buildFilterConfig(filter, mock(ProxyManagerWrapper.class), properties.getOnCacheError(), properties.getHeaderStyle()).getHeaderStyle())
                .isEqualTo(RateLimitHeaderStyle.BOTH);

        filter.setHideHttpResponseHeaders(true);
        assertThat(support.buildFilterConfig(filter, mock(ProxyManagerWrapper.class), properties.getOnCacheError(), properties.getHeaderStyle()).effectiveHeaderStyle())
                .isEqualTo(RateLimitHeaderStyle.NONE);

        assertThat(support.buildFilterConfig(new Bucket4JConfiguration(), mock(ProxyManagerWrapper.class)).getHeaderStyle())
                .isEqualTo(RateLimitHeaderStyle.LEGACY);
        assertThat(support.buildFilterConfig(new Bucket4JConfiguration(), mock(ProxyManagerWrapper.class), null).getHeaderStyle())
                .isEqualTo(RateLimitHeaderStyle.LEGACY);
    }

    @Test
    void cached_higher_or_equal_version_wins() {
        Map<String, ExecutePredicate<Object>> predicates = Map.of();
        CacheManager<String, Bucket4JConfiguration> cache = new InMemoryCacheManager();
        var configuration = new FilterConfigurationSupport<Object, Object>(
                mock(RateLimitService.class),
                cache,
                List.<MetricHandler>of(),
                predicates);

        Bucket4JConfiguration cached = configurationWithVersions("filter", 2, 5);
        cache.setValue("filter", cached);

        Bucket4JConfiguration incomingLower = configurationWithVersions("filter", 1, 99);
        assertThat(configuration.getOrUpdateConfigurationFromCache(incomingLower)).isSameAs(cached);

        Bucket4JConfiguration incomingEqual = configurationWithVersions("filter", 2, 5);
        assertThat(configuration.getOrUpdateConfigurationFromCache(incomingEqual)).isSameAs(cached);
    }

    @Test
    void incoming_higher_version_overrides_cache() {
        Map<String, ExecutePredicate<Object>> predicates = Map.of();
        CacheManager<String, Bucket4JConfiguration> cache = new InMemoryCacheManager();
        var configuration = new FilterConfigurationSupport<Object, Object>(
                mock(RateLimitService.class),
                cache,
                List.<MetricHandler>of(),
                predicates);

        Bucket4JConfiguration cached = configurationWithVersions("filter", 2, 5);
        cache.setValue("filter", cached);

        Bucket4JConfiguration incomingHigher = configurationWithVersions("filter", 2, 6);

        assertThat(configuration.getOrUpdateConfigurationFromCache(incomingHigher)).isSameAs(incomingHigher);
        assertThat(cache.getValue("filter")).isSameAs(incomingHigher);
    }

    @Test
    void concurrent_updates_cannot_overwrite_higher_version() throws Exception {
        var storage = new ConcurrentHashMap<String, Bucket4JConfiguration>();
        var bothRead = new CountDownLatch(2);
        var higherWritten = new CountDownLatch(1);
        var cache = new InMemoryCacheManager(storage) {
            @Override
            public Bucket4JConfiguration updateIf(String key, Bucket4JConfiguration value, Predicate<Bucket4JConfiguration> condition) {
                boolean[] firstRead = {true};
                return AtomicCacheUpdate.update(value, condition, () -> {
                    var current = storage.get(key);
                    if (firstRead[0]) {
                        firstRead[0] = false;
                        bothRead.countDown();
                        await(bothRead);
                    }
                    return current;
                }, (oldValue, newValue) -> {
                    if (newValue.getMinorVersion() == 2) {
                        await(higherWritten);
                    }
                    boolean updated = oldValue == null
                            ? storage.putIfAbsent(key, newValue) == null
                            : storage.replace(key, oldValue, newValue);
                    if (newValue.getMinorVersion() == 3) {
                        higherWritten.countDown();
                    }
                    return updated;
                });
            }
        };
        var first = new FilterConfigurationSupport<Object, Object>(mock(RateLimitService.class), cache, List.of(), Map.of());
        var second = new FilterConfigurationSupport<Object, Object>(mock(RateLimitService.class), cache, List.of(), Map.of());
        var lower = configurationWithVersions("filter", 1, 2);
        var higher = configurationWithVersions("filter", 1, 3);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var lowerResult = executor.submit(() -> first.getOrUpdateConfigurationFromCache(lower));
            var higherResult = executor.submit(() -> second.getOrUpdateConfigurationFromCache(higher));
            assertThat(lowerResult.get(10, TimeUnit.SECONDS)).isSameAs(higher);
            assertThat(higherResult.get(10, TimeUnit.SECONDS)).isSameAs(higher);
            assertThat(cache.getValue("filter")).isSameAs(higher);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void no_cache_or_id_returns_original_configuration() {
        var noCache = new FilterConfigurationSupport<Object, Object>(mock(RateLimitService.class), null, List.of(), Map.of());
        var cache = new InMemoryCacheManager();
        var withCache = new FilterConfigurationSupport<Object, Object>(mock(RateLimitService.class), cache, List.of(), Map.of());
        var noId = configurationWithVersions(null, 1, 1);
        var withId = configurationWithVersions("filter", 1, 1);
        assertThat(noCache.getOrUpdateConfigurationFromCache(withId)).isSameAs(withId);
        assertThat(withCache.getOrUpdateConfigurationFromCache(noId)).isSameAs(noId);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for concurrent update");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static Bucket4JConfiguration configurationWithVersions(String id, long major, long minor) {
        Bucket4JConfiguration configuration = new Bucket4JConfiguration();
        configuration.setId(id);
        configuration.setMajorVersion(major);
        configuration.setMinorVersion(minor);
        return configuration;
    }

    private static class InMemoryCacheManager implements CacheManager<String, Bucket4JConfiguration> {
        private final ConcurrentHashMap<String, Bucket4JConfiguration> values;

        private InMemoryCacheManager() {
            this(new ConcurrentHashMap<>());
        }

        private InMemoryCacheManager(ConcurrentHashMap<String, Bucket4JConfiguration> values) {
            this.values = values;
        }

        @Override
        public Bucket4JConfiguration getValue(String key) {
            return values.get(key);
        }

        @Override
        public void setValue(String key, Bucket4JConfiguration configuration) {
            values.put(key, configuration);
        }

        @Override
        public Bucket4JConfiguration updateIf(String key, Bucket4JConfiguration value, Predicate<Bucket4JConfiguration> condition) {
            return AtomicCacheUpdate.update(value, condition, () -> values.get(key),
                    (oldValue, newValue) -> oldValue == null
                            ? values.putIfAbsent(key, newValue) == null : values.replace(key, oldValue, newValue));
        }
    }
}
