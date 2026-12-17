package com.giffing.bucket4j.spring.boot.starter.cache.ignite;

import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;
import org.apache.ignite.IgniteCache;

import java.util.function.Predicate;

public class IgniteCacheManager<K, V> implements CacheManager<K, V> {

    private final IgniteCache<K, V> cache;

    public IgniteCacheManager(IgniteCache<K, V> cache) {
        this.cache = cache;
    }

    @Override
    public V getValue(K key) {
        return cache.get(key);
    }

    @Override
    public void setValue(K key, V value) {
        cache.put(key, value);
    }

    @Override
    public V updateIf(K key, V newValue, Predicate<V> shouldUpdate) {
        return AtomicCacheUpdate.update(newValue, shouldUpdate, () -> cache.get(key),
                (oldValue, value) -> oldValue == null
                        ? cache.putIfAbsent(key, value) : cache.replace(key, oldValue, value));
    }
}
