package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CaffeineConfigCacheManagerTest {

    @Test
    void should_publish_only_updates_and_retain_the_selected_value() {
        List<Object> events = new ArrayList<>();
        var manager = new CaffeineConfigCacheManager(events::add, new CaffeineCacheResolver.ProxyManagers(),
                new Bucket4JBootProperties());
        var first = configuration(1);
        var second = configuration(2);
        var third = configuration(3);

        assertThat(manager.updateIf("key", first, Objects::isNull)).isEqualTo(first);
        assertThat(manager.updateIf("key", second, old -> false)).isEqualTo(first);
        manager.setValue("key", second);
        assertThat(manager.updateIf("key", third, old -> old.getMinorVersion() < 3)).isEqualTo(third);

        assertThat(manager.getValue("key")).isEqualTo(third);
        assertThat(events).containsExactly(new CacheUpdateEvent<>("key", first, second),
                new CacheUpdateEvent<>("key", second, third));
    }

    @Test
    void should_reject_conflicting_options_without_mutating_the_cached_configuration() {
        List<Object> events = new ArrayList<>();
        var properties = new Bucket4JBootProperties();
        properties.setProxy(proxy(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1)));
        var manager = new CaffeineConfigCacheManager(events::add, new CaffeineCacheResolver.ProxyManagers(), properties);
        var original = configuration(1);
        manager.setValue("key", original);
        original.setMinorVersion(9);

        var update = manager.getValue("key");
        update.setMinorVersion(2);
        update.setProxy(proxy(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(2)));
        assertThatThrownBy(() -> manager.setValue("key", update))
                .isInstanceOf(ProxyManagerConfigurationException.class);
        assertThatThrownBy(() -> manager.updateIf("key", update, old -> true))
                .isInstanceOf(ProxyManagerConfigurationException.class);
        assertThatThrownBy(() -> manager.setValue("other-key", update))
                .isInstanceOf(ProxyManagerConfigurationException.class);

        assertThat(manager.getValue("key").getMinorVersion()).isEqualTo(1);
        assertThat(manager.getValue("key").getProxy()).isNull();
        assertThat(manager.getValue("other-key")).isNull();
        assertThat(events).isEmpty();
        assertThat(manager.updateIf("key", update, old -> false).getMinorVersion()).isEqualTo(1);

        update.setProxy(proxy(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1)));
        manager.setValue("key", update);
        update.getProxy().getExpiration().setDuration(Duration.ofHours(1));
        ((Bucket4JConfiguration) ((CacheUpdateEvent<?, ?>) events.get(0)).getNewValue())
                .getProxy().getExpiration().setDuration(Duration.ofHours(2));
        assertThat(manager.getValue("key").getProxy().getExpiration().getDuration()).isEqualTo(Duration.ofMinutes(1));
        assertThat(events).hasSize(1);
    }

    @Test
    void should_atomically_keep_the_largest_value_during_concurrent_updates() throws Exception {
        var manager = new CaffeineConfigCacheManager(event -> {}, new CaffeineCacheResolver.ProxyManagers(),
                new Bucket4JBootProperties());
        var executor = Executors.newFixedThreadPool(8);
        try {
            var tasks = IntStream.range(1, 101)
                    .<Callable<Bucket4JConfiguration>>mapToObj(value -> () -> manager.updateIf("key",
                            configuration(value), old -> old == null || old.getMinorVersion() < value))
                    .toList();
            for (var result : executor.invokeAll(tasks)) {
                result.get(2, TimeUnit.SECONDS);
            }
            assertThat(manager.getValue("key").getMinorVersion()).isEqualTo(100);
        } finally {
            executor.shutdownNow();
        }
    }

    private static Bucket4JConfiguration configuration(long version) {
        var configuration = new Bucket4JConfiguration();
        configuration.setMinorVersion(version);
        return configuration;
    }

    private static ProxyManagerProperties proxy(ExpirationStrategy strategy, Duration duration) {
        return ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(strategy, duration))
                .build();
    }
}
