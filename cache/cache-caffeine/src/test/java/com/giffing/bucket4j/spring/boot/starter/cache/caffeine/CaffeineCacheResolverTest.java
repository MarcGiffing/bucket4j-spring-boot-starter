package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricBucketListener;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ConsumeRequest;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class CaffeineCacheResolverTest {

    @Test
    void should_share_buckets_between_sync_and_async_resolvers_and_isolate_cache_names() {
        var managers = new CaffeineCacheResolver.ProxyManagers();
        var sync = new CaffeineCacheResolver.Synchronous(managers);
        var async = new CaffeineCacheResolver.Asynchronous(managers);
        var request = request();

        assertThat(sync.resolve("first").tryConsumeAndReturnRemaining(request).getRateLimitResult().isConsumed()).isTrue();
        assertThat(async.resolve("first").tryConsumeAndReturnRemaining(request)
                .getRateLimitResultCompletableFuture().orTimeout(2, TimeUnit.SECONDS).join().isConsumed()).isFalse();
        assertThat(sync.resolve("second").tryConsumeAndReturnRemaining(request).getRateLimitResult().isConsumed()).isTrue();
    }

    @Test
    void should_expire_buckets_using_proxy_options() {
        var resolver = new CaffeineCacheResolver.Synchronous(new CaffeineCacheResolver.ProxyManagers());
        var properties = properties(ExpirationStrategy.FIXED_TTL, Duration.ofMillis(100));
        var manager = resolver.resolve("cache", properties);
        var request = request();

        assertThat(manager.tryConsumeAndReturnRemaining(request).getRateLimitResult().isConsumed()).isTrue();
        await().pollInterval(Duration.ofMillis(200)).atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(manager.tryConsumeAndReturnRemaining(request).getRateLimitResult().isConsumed()).isTrue());
    }

    @Test
    void should_reject_conflicting_options_for_the_same_cache() {
        var managers = new CaffeineCacheResolver.ProxyManagers();
        var sync = new CaffeineCacheResolver.Synchronous(managers);
        var async = new CaffeineCacheResolver.Asynchronous(managers);
        sync.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1)));

        assertThatThrownBy(() -> async.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(2))))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("same proxy options");
        assertThat(async.resolve("other", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(2)))).isNotNull();
    }

    @Test
    void should_reject_invalid_expiration_options() {
        var resolver = new CaffeineCacheResolver.Synchronous(new CaffeineCacheResolver.ProxyManagers());

        assertThatThrownBy(() -> resolver.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, null)))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("expiration duration");
    }

    private static ProxyManagerProperties properties(ExpirationStrategy strategy, Duration duration) {
        return ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(strategy, duration))
                .build();
    }

    private static ConsumeRequest request() {
        var configuration = BucketConfiguration.builder()
                .addLimit(limit -> limit.capacity(1).refillGreedy(1, Duration.ofMinutes(1)))
                .build();
        return ConsumeRequest.builder()
                .key("key")
                .bucket(new ConsumeRequest.BucketDefinition(configuration, 1, TokensInheritanceStrategy.RESET))
                .numTokens(1)
                .metricBucketListener(new MetricBucketListener("test", List.of(), List.of(), List.of()))
                .build();
    }
}
