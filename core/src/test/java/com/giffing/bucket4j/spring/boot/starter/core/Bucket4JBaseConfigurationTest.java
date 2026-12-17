package com.giffing.bucket4j.spring.boot.starter.core;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicate;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class Bucket4JBaseConfigurationTest {

    @Test
    void cachedHigherOrEqualVersionWins() {
        Map<String, ExecutePredicate<Object>> predicates = Map.of();
        CacheManager<String, Bucket4JConfiguration> cache = new InMemoryCacheManager();
        TestConfiguration configuration = new TestConfiguration(
                mock(RateLimitService.class),
                cache,
                List.<MetricHandler>of(),
                predicates);

        Bucket4JConfiguration cached = configurationWithVersions("filter", 2, 5);
        cache.setValue("filter", cached);

        Bucket4JConfiguration incomingLower = configurationWithVersions("filter", 1, 99);
        assertThat(configuration.resolve(incomingLower)).isSameAs(cached);

        Bucket4JConfiguration incomingEqual = configurationWithVersions("filter", 2, 5);
        assertThat(configuration.resolve(incomingEqual)).isSameAs(cached);
    }

    @Test
    void incomingHigherVersionOverridesCache() {
        Map<String, ExecutePredicate<Object>> predicates = Map.of();
        CacheManager<String, Bucket4JConfiguration> cache = new InMemoryCacheManager();
        TestConfiguration configuration = new TestConfiguration(
                mock(RateLimitService.class),
                cache,
                List.<MetricHandler>of(),
                predicates);

        Bucket4JConfiguration cached = configurationWithVersions("filter", 2, 5);
        cache.setValue("filter", cached);

        Bucket4JConfiguration incomingHigher = configurationWithVersions("filter", 2, 6);

        assertThat(configuration.resolve(incomingHigher)).isSameAs(incomingHigher);
        assertThat(cache.getValue("filter")).isSameAs(incomingHigher);
    }

    @Test
    void concurrentUpdatesCannotOverwriteHigherVersion() throws Exception {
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
        var first = new TestConfiguration(mock(RateLimitService.class), cache, List.of(), Map.of());
        var second = new TestConfiguration(mock(RateLimitService.class), cache, List.of(), Map.of());
        var lower = configurationWithVersions("filter", 1, 2);
        var higher = configurationWithVersions("filter", 1, 3);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var lowerResult = executor.submit(() -> first.resolve(lower));
            var higherResult = executor.submit(() -> second.resolve(higher));
            assertThat(lowerResult.get(10, TimeUnit.SECONDS)).isSameAs(higher);
            assertThat(higherResult.get(10, TimeUnit.SECONDS)).isSameAs(higher);
            assertThat(cache.getValue("filter")).isSameAs(higher);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void noCacheOrIdReturnsOriginalConfiguration() {
        var noCache = new TestConfiguration(mock(RateLimitService.class), null, List.of(), Map.of());
        var cache = new InMemoryCacheManager();
        var withCache = new TestConfiguration(mock(RateLimitService.class), cache, List.of(), Map.of());
        var noId = configurationWithVersions(null, 1, 1);
        var withId = configurationWithVersions("filter", 1, 1);
        assertThat(noCache.resolve(withId)).isSameAs(withId);
        assertThat(withCache.resolve(noId)).isSameAs(noId);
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

    private static class TestConfiguration extends Bucket4JBaseConfiguration<Object, Object> {
        private TestConfiguration(
                RateLimitService rateLimitService,
                CacheManager<String, Bucket4JConfiguration> cacheManager,
                List<MetricHandler> metricHandlers,
                Map<String, ExecutePredicate<Object>> executePredicates) {
            super(rateLimitService, cacheManager, metricHandlers, executePredicates);
        }

        private Bucket4JConfiguration resolve(Bucket4JConfiguration configuration) {
            return getOrUpdateConfigurationFromCache(configuration);
        }

        @Override
        public void onCacheUpdateEvent(CacheUpdateEvent<String, Bucket4JConfiguration> event) {
        }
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
