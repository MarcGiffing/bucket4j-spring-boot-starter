package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import io.github.bucket4j.distributed.proxy.ProxyManager;

/**
 * The CacheResolver is used to resolve Bucket4js {@link ProxyManager} by
 * a given cache name. Each cache implementation should implement this interface.
 * <p>
 * But the interface shouldn't be implemented directly. The CacheResolver is divided
 * to the blocking {@link SyncCacheResolver} and the asynchronous {@link AsyncCacheResolver}.
 *
 */
public interface CacheResolver {

    ProxyManagerWrapper resolve(String cacheName);

    /**
     * Resolves the {@link ProxyManager} with the given options. Implementations which don't support
     * ProxyManager options only accept options without custom settings.
     */
    default ProxyManagerWrapper resolve(String cacheName, ProxyManagerProperties proxyProperties) {
        if (proxyProperties != null && proxyProperties.hasCustomSettings()) {
            throw new ProxyManagerConfigurationException(cacheName,
                    "The cache resolver %s does not support ProxyManager options (bucket4j.proxy) for cache '%s'"
                            .formatted(getClass().getName(), cacheName));
        }
        return resolve(cacheName);
    }
}
