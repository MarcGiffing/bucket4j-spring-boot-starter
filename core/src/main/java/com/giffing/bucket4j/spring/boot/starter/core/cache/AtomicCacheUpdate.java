package com.giffing.bucket4j.spring.boot.starter.core.cache;

import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class AtomicCacheUpdate {

    private AtomicCacheUpdate() {
    }

    public static <V> V update(V newValue, Predicate<V> shouldUpdate, Supplier<V> get,
                               BiPredicate<V, V> compareAndSet) {
        Objects.requireNonNull(newValue, "newValue");
        Objects.requireNonNull(shouldUpdate, "shouldUpdate");
        while (true) {
            V current = get.get();
            if (!shouldUpdate.test(current)) {
                return current;
            }
            if (compareAndSet.test(current, newValue)) {
                return newValue;
            }
        }
    }
}
