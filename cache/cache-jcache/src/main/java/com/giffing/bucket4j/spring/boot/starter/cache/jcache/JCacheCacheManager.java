package com.giffing.bucket4j.spring.boot.starter.cache.jcache;

import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;

import javax.cache.Cache;
import java.util.function.Predicate;

public class JCacheCacheManager<K, V> implements CacheManager<K, V> {

    private final Cache<K, V> cache;

    protected JCacheCacheManager(Cache<K, V> cache) {
        this.cache = cache;
    }

    @Override
    public V getValue(K key) {
        return this.cache.get(key);
    }

    @Override
    public void setValue(K key, V value) {
        this.cache.put(key, value);
    }

    @Override
    public V updateIf(K key, V newValue, Predicate<V> shouldUpdate) {
        return AtomicCacheUpdate.update(newValue, shouldUpdate, () -> cache.get(key),
                (oldValue, value) -> oldValue == null
                        ? cache.putIfAbsent(key, value) : cache.replace(key, oldValue, value));
    }
}
