package com.giffing.bucket4j.spring.boot.starter.cache.ignite;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.grid.ignite.thick.Bucket4jIgniteThick;
import org.apache.ignite.Ignite;

public class IgniteCacheResolver extends AbstractCacheResolverTemplate<String> implements AsyncCacheResolver {

    private final Ignite ignite;

    public IgniteCacheResolver(Ignite ignite) {
        this.ignite = ignite;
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
        org.apache.ignite.IgniteCache<String, byte[]> cache = ignite.cache(cacheName);
        return new Bucket4jIgniteThick.IgniteProxyManagerBuilder<>(cache);
    }
}
