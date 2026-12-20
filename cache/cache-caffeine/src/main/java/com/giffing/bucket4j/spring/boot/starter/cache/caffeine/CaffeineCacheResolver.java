package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.caffeine.Bucket4jCaffeine;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

abstract class CaffeineCacheResolver extends AbstractCacheResolverTemplate<String> {

    private final ProxyManagers proxyManagers;

    CaffeineCacheResolver(ProxyManagers proxyManagers) {
        this.proxyManagers = proxyManagers;
    }

    @Override
    public String castStringToCacheKey(String key) {
        return key;
    }

    @Override
    protected AbstractProxyManagerBuilder<String, ? extends AbstractProxyManager<String>, ?> getProxyManagerBuilder(String cacheName) {
        return Bucket4jCaffeine.<String>builderFor(Caffeine.newBuilder());
    }

    @Override
    protected AbstractProxyManager<String> createProxyManager(String cacheName, ProxyManagerProperties properties) {
        return proxyManagers.get(cacheName, properties, () -> super.createProxyManager(cacheName, properties));
    }

    @Override
    public AbstractProxyManager<String> getProxyManager(String cacheName) {
        return createProxyManager(cacheName, ProxyManagerProperties.merge(null, null));
    }

    static final class Synchronous extends CaffeineCacheResolver implements SyncCacheResolver {
        Synchronous(ProxyManagers proxyManagers) {
            super(proxyManagers);
        }

        @Override
        public boolean isAsync() {
            return false;
        }
    }

    static final class Asynchronous extends CaffeineCacheResolver implements AsyncCacheResolver {
        Asynchronous(ProxyManagers proxyManagers) {
            super(proxyManagers);
        }

        @Override
        public boolean isAsync() {
            return true;
        }
    }

    static final class ProxyManagers {
        private final ConcurrentMap<String, Entry> managers = new ConcurrentHashMap<>();

        AbstractProxyManager<String> get(String cacheName, ProxyManagerProperties properties,
                                         Supplier<AbstractProxyManager<String>> create) {
            var strategy = properties.getEffectiveExpirationStrategy();
            var duration = strategy == ExpirationStrategy.DEFAULT || strategy == ExpirationStrategy.NONE
                    ? null : properties.getExpirationDuration();
            var options = new Options(strategy, duration, properties.getRequestTimeout());
            var entry = managers.computeIfAbsent(cacheName, name -> new Entry(options, create.get()));
            if (!entry.options().equals(options)) {
                throw new ProxyManagerConfigurationException(cacheName,
                        "Caffeine cache '%s' must use the same proxy options for all filters and methods".formatted(cacheName));
            }
            return entry.manager();
        }

        private record Options(ExpirationStrategy strategy, Duration duration, Duration requestTimeout) {
        }

        private record Entry(Options options, AbstractProxyManager<String> manager) {
        }
    }
}
