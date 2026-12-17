package com.giffing.bucket4j.spring.boot.starter.cache.infinispan;

import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;
import org.infinispan.Cache;

import java.util.function.Predicate;

public class InfinispanCacheManager<K, V> implements CacheManager<K, V> {

    private final Cache<K, V> cache;

    public InfinispanCacheManager(Cache<K, V> cache) {
        this.cache = cache;
    }

    @Override
    public V getValue(K key) {
        return cache.get(key);
    }

    @Override
    public void setValue(K key, V value) {
        this.cache.put(key, value);
    }

    @Override
    public V updateIf(K key, V newValue, Predicate<V> shouldUpdate) {
        return AtomicCacheUpdate.update(newValue, shouldUpdate, () -> cache.get(key),
                (oldValue, value) -> oldValue == null
                        ? cache.putIfAbsent(key, value) == null : cache.replace(key, oldValue, value));
    }
}
