package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.util.SerializationUtils;

import java.util.Objects;
import java.util.function.Predicate;

class CaffeineConfigCacheManager implements CacheManager<String, Bucket4JConfiguration> {

    private final Cache<String, Bucket4JConfiguration> cache = Caffeine.newBuilder().build();
    private final ApplicationEventPublisher eventPublisher;
    private final CaffeineCacheResolver.Synchronous validationResolver;
    private final Bucket4JBootProperties properties;

    CaffeineConfigCacheManager(ApplicationEventPublisher eventPublisher,
                               CaffeineCacheResolver.ProxyManagers proxyManagers, Bucket4JBootProperties properties) {
        this.eventPublisher = eventPublisher;
        this.validationResolver = new CaffeineCacheResolver.Synchronous(proxyManagers);
        this.properties = properties;
    }

    @Override
    public Bucket4JConfiguration getValue(String key) {
        return copy(cache.getIfPresent(key));
    }

    @Override
    public synchronized void setValue(String key, Bucket4JConfiguration value) {
        var newValue = copy(Objects.requireNonNull(value, "value"));
        validate(newValue);
        var oldValue = cache.asMap().put(key, newValue);
        publishUpdate(key, oldValue, newValue);
    }

    @Override
    public synchronized Bucket4JConfiguration updateIf(String key, Bucket4JConfiguration newValue,
                                                        Predicate<Bucket4JConfiguration> shouldUpdate) {
        Objects.requireNonNull(newValue, "newValue");
        Objects.requireNonNull(shouldUpdate, "shouldUpdate");
        var oldValue = cache.getIfPresent(key);
        if (!shouldUpdate.test(copy(oldValue))) {
            return copy(oldValue);
        }
        var snapshot = copy(newValue);
        validate(snapshot);
        cache.put(key, snapshot);
        publishUpdate(key, oldValue, snapshot);
        return copy(snapshot);
    }

    private void validate(Bucket4JConfiguration configuration) {
        validationResolver.resolve(configuration.getCacheName(),
                ProxyManagerProperties.merge(properties.getProxy(), configuration.getProxy()));
    }

    private void publishUpdate(String key, Bucket4JConfiguration oldValue, Bucket4JConfiguration newValue) {
        if (oldValue != null) {
            eventPublisher.publishEvent(new CacheUpdateEvent<>(key, copy(oldValue), copy(newValue)));
        }
    }

    private static Bucket4JConfiguration copy(Bucket4JConfiguration configuration) {
        return configuration == null ? null : SerializationUtils.clone(configuration);
    }
}
