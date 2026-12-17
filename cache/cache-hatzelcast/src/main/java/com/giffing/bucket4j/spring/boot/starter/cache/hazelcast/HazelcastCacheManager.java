package com.giffing.bucket4j.spring.boot.starter.cache.hazelcast;

import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AtomicCacheUpdate;
import com.hazelcast.map.IMap;

import java.util.function.Predicate;

public class HazelcastCacheManager<K, V> implements CacheManager<K, V> {

    private final IMap<K, V> map;

    public HazelcastCacheManager(IMap<K, V> map) {
        this.map = map;
    }

    @Override
    public V getValue(K key) {
        return this.map.get(key);
    }

    @Override
    public void setValue(K key, V value) {
        this.map.put(key, value);
    }

    @Override
    public V updateIf(K key, V newValue, Predicate<V> shouldUpdate) {
        return AtomicCacheUpdate.update(newValue, shouldUpdate, () -> map.get(key),
                (oldValue, value) -> oldValue == null
                        ? map.putIfAbsent(key, value) == null : map.replace(key, oldValue, value));
    }
}
