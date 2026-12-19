package com.giffing.bucket4j.spring.boot.starter.cache.infinispan;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.grid.infinispan.Bucket4jInfinispan;
import org.infinispan.AdvancedCache;
import org.infinispan.Cache;
import org.infinispan.functional.FunctionalMap;
import org.infinispan.manager.CacheContainer;

public class InfinispanCacheResolver extends AbstractCacheResolverTemplate<String> implements AsyncCacheResolver {

    private final CacheContainer cacheContainer;

    public InfinispanCacheResolver(CacheContainer cacheContainer) {
        this.cacheContainer = cacheContainer;
    }

    @Override
    public String castStringToCacheKey(String key) {
        return key;
    }

    @Override
    public boolean isAsync() {
        return true;
    }

    @Override
    protected AbstractProxyManagerBuilder<String, ? extends AbstractProxyManager<String>, ?> getProxyManagerBuilder(String cacheName) {
        Cache<String, byte[]> cache = cacheContainer.getCache(cacheName);
        return Bucket4jInfinispan.entryProcessorBasedBuilder(toMap(cache));
    }

    private static FunctionalMap.ReadWriteMap<String, byte[]> toMap(Cache<String, byte[]> cache) {
        AdvancedCache<String, byte[]> advancedCache = cache.getAdvancedCache();
        return FunctionalMap.create(advancedCache).toReadWriteMap();
    }
}
