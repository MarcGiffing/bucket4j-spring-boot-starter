package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.expiration.FixedTtlExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.util.ComparableByContent;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class AbstractCacheResolverTemplateTest {

    @Test
    void should_keep_preconfigured_expiration_when_no_options_are_configured() {
        var resolver = new TestCacheResolver(true);

        resolver.resolve("cache");

        var builder = resolver.lastBuilder();
        assertThat(builder.getExpirationAfterWrite()).containsSame(TestBuilder.DEFAULT_EXPIRATION);
        assertThat(builder.getRequestTimeoutNanos()).isEmpty();
    }

    @Test
    void should_apply_fixed_ttl_and_request_timeout() {
        var resolver = new TestCacheResolver(true);

        resolver.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(5), Duration.ofSeconds(2)));

        var builder = resolver.lastBuilder();
        assertThat(builder.getExpirationAfterWrite()).get()
                .isInstanceOf(FixedTtlExpirationAfterWriteStrategy.class)
                .matches(strategy -> equalsByContent(strategy, ExpirationAfterWriteStrategy.fixedTimeToLive(Duration.ofMinutes(5))));
        assertThat(builder.getRequestTimeoutNanos()).contains(Duration.ofSeconds(2).toNanos());
    }

    @Test
    void should_remove_preconfigured_expiration_with_strategy_none() {
        var resolver = new TestCacheResolver(true);

        resolver.resolve("cache", properties(ExpirationStrategy.NONE, null, null));

        assertThat(resolver.lastBuilder().getExpirationAfterWrite()).isEmpty();
    }

    @Test
    void should_fail_when_expiration_is_not_supported_by_cache() {
        var resolver = new TestCacheResolver(false);
        var properties = properties(ExpirationStrategy.REFILL_UP_TO_MAX, Duration.ofSeconds(10), null);

        assertThatThrownBy(() -> resolver.resolve("cache", properties))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("does not support the expiration strategy");
    }

    @Test
    void should_fail_when_expiration_duration_is_missing() {
        var resolver = new TestCacheResolver(true);
        var properties = properties(ExpirationStrategy.FIXED_TTL, null, null);

        assertThatThrownBy(() -> resolver.resolve("cache", properties))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("requires a positive expiration duration");
    }

    @Test
    void should_fail_when_request_timeout_is_not_positive() {
        var resolver = new TestCacheResolver(true);
        var properties = properties(null, null, Duration.ZERO);

        assertThatThrownBy(() -> resolver.resolve("cache", properties))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("request timeout");
    }

    @Test
    void should_reuse_proxy_manager_for_same_cache_and_options() {
        var resolver = new TestCacheResolver(true);

        resolver.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1), null));
        resolver.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1), null));
        resolver.resolve("cache", properties(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(2), null));
        resolver.resolve("other-cache", null);

        assertThat(resolver.builders).hasSize(3);
    }

    @Test
    void should_still_provide_proxy_manager_via_public_get_proxy_manager() {
        var resolver = new TestCacheResolver(true);

        assertThat(resolver.getProxyManager("cache")).isNotNull();
        assertThat(resolver.lastBuilder().getExpirationAfterWrite()).containsSame(TestBuilder.DEFAULT_EXPIRATION);
    }

    @Test
    void should_fail_when_legacy_resolver_gets_custom_options() {
        var resolver = new LegacyCacheResolver();

        assertThat(resolver.resolve("cache")).isNotNull();
        assertThatThrownBy(() -> resolver.resolve("cache", properties(null, null, Duration.ofSeconds(1))))
                .isInstanceOf(ProxyManagerConfigurationException.class)
                .hasMessageContaining("does not support ProxyManager options");
    }

    private static ProxyManagerProperties properties(ExpirationStrategy strategy, Duration duration, Duration requestTimeout) {
        return ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(strategy, duration))
                .requestTimeout(requestTimeout)
                .build();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean equalsByContent(ExpirationAfterWriteStrategy actual, ExpirationAfterWriteStrategy expected) {
        return ((ComparableByContent) actual).equalsByContent((ComparableByContent) expected);
    }

    private static class TestCacheResolver extends AbstractCacheResolverTemplate<String> implements SyncCacheResolver {

        private final boolean expirationSupported;

        private final List<TestBuilder> builders = new ArrayList<>();

        TestCacheResolver(boolean expirationSupported) {
            this.expirationSupported = expirationSupported;
        }

        TestBuilder lastBuilder() {
            return builders.get(builders.size() - 1);
        }

        @Override
        public String castStringToCacheKey(String key) {
            return key;
        }

        @Override
        public boolean isAsync() {
            return false;
        }

        @Override
        protected AbstractProxyManagerBuilder<String, ? extends AbstractProxyManager<String>, ?> getProxyManagerBuilder(String cacheName) {
            var builder = new TestBuilder(expirationSupported);
            builders.add(builder);
            return builder;
        }
    }

    private static class LegacyCacheResolver extends AbstractCacheResolverTemplate<String> implements SyncCacheResolver {

        @Override
        public String castStringToCacheKey(String key) {
            return key;
        }

        @Override
        public boolean isAsync() {
            return false;
        }

        @Override
        @SuppressWarnings("unchecked")
        public AbstractProxyManager<String> getProxyManager(String cacheName) {
            return mock(AbstractProxyManager.class);
        }
    }

    private static class TestBuilder extends AbstractProxyManagerBuilder<String, AbstractProxyManager<String>, TestBuilder> {

        static final ExpirationAfterWriteStrategy DEFAULT_EXPIRATION = ExpirationAfterWriteStrategy.fixedTimeToLive(Duration.ofSeconds(10));

        private final boolean expirationSupported;

        TestBuilder(boolean expirationSupported) {
            this.expirationSupported = expirationSupported;
            if (expirationSupported) {
                expirationAfterWrite(DEFAULT_EXPIRATION);
            }
        }

        @Override
        public boolean isExpireAfterWriteSupported() {
            return expirationSupported;
        }

        @Override
        @SuppressWarnings("unchecked")
        public AbstractProxyManager<String> build() {
            return mock(AbstractProxyManager.class);
        }
    }

}
