package com.giffing.bucket4j.spring.boot.starter.general.tests;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

public final class AtomicCacheManagerAssertions {

    private AtomicCacheManagerAssertions() {
    }

    public static void verify(CacheManager<String, Bucket4JConfiguration> first,
                              CacheManager<String, Bucket4JConfiguration> second) throws Exception {
        String key = "atomic-test-" + UUID.randomUUID();
        Bucket4JConfiguration initial = configuration(key, 1);
        Bucket4JConfiguration lower = configuration(key, 2);
        Bucket4JConfiguration higher = configuration(key, 3);
        assertThat(first.updateIf(key, initial, current -> current == null)).isEqualTo(initial);
        assertThat(second.updateIf(key, lower, current -> false)).isEqualTo(initial);

        var lowerRead = new CountDownLatch(1);
        var releaseLower = new CountDownLatch(1);
        var executor = Executors.newSingleThreadExecutor();
        try {
            var result = executor.submit(() -> first.updateIf(key, lower, current -> {
                if (current.getMinorVersion() == 1) {
                    lowerRead.countDown();
                    try {
                        if (!releaseLower.await(10, TimeUnit.SECONDS)) {
                            throw new AssertionError("Timed out waiting for higher version");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(e);
                    }
                }
                return current.getBucket4JVersionNumber() < lower.getBucket4JVersionNumber();
            }));
            assertThat(lowerRead.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(second.updateIf(key, higher,
                    current -> current.getBucket4JVersionNumber() < higher.getBucket4JVersionNumber()))
                    .isEqualTo(higher);
            releaseLower.countDown();
            assertThat(result.get(10, TimeUnit.SECONDS)).isEqualTo(higher);
            assertThat(first.getValue(key)).isEqualTo(higher);
        } finally {
            releaseLower.countDown();
            executor.shutdownNow();
        }
    }

    private static Bucket4JConfiguration configuration(String key, long minorVersion) {
        var config = new Bucket4JConfiguration();
        config.setId(key);
        config.setMinorVersion(minorVersion);
        var rateLimit = new RateLimit();
        rateLimit.getExecutePredicates().add(new ExecutePredicateDefinition("PREDICATE=value"));
        config.getRateLimits().add(rateLimit);
        return config;
    }
}
