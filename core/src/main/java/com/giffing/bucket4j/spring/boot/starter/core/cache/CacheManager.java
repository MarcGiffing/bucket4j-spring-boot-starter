package com.giffing.bucket4j.spring.boot.starter.core.cache;

import java.util.function.Predicate;

public interface CacheManager<K, V> {
    V getValue(K key);

    void setValue(K key, V value);

    /**
     * Atomically installs a non-null newValue if the condition accepts the current value (null if absent).
     * The condition must be side-effect-free as it may be evaluated more than once.
     * Returns the value selected at the atomic decision point.
     * Values must support the backend's conditional replacement semantics, including stable equality
     * across serialization where the backend compares values using equals.
     */
    V updateIf(K key, V newValue, Predicate<V> shouldUpdate);
}
