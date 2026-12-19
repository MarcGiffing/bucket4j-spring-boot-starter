package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ProxyManagerPropertiesTest {

    @Test
    void should_use_default_strategy_when_nothing_is_configured() {
        var merged = ProxyManagerProperties.merge(null, null);

        assertThat(merged.getEffectiveExpirationStrategy()).isEqualTo(ExpirationStrategy.DEFAULT);
        assertThat(merged.hasCustomSettings()).isFalse();
    }

    @Test
    void should_inherit_global_values_which_are_not_overridden() {
        var global = ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(ExpirationStrategy.REFILL_UP_TO_MAX, Duration.ofSeconds(30)))
                .requestTimeout(Duration.ofSeconds(1))
                .build();
        var override = ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(ExpirationStrategy.FIXED_TTL, null))
                .build();

        var merged = ProxyManagerProperties.merge(global, override);

        assertThat(merged.getEffectiveExpirationStrategy()).isEqualTo(ExpirationStrategy.FIXED_TTL);
        assertThat(merged.getExpirationDuration()).isEqualTo(Duration.ofSeconds(30));
        assertThat(merged.getRequestTimeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(merged.hasCustomSettings()).isTrue();
    }

    @Test
    void should_not_modify_the_given_properties_on_merge() {
        var global = ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(ExpirationStrategy.NONE, null))
                .build();
        var copy = global.toBuilder().build();

        ProxyManagerProperties.merge(global, ProxyManagerProperties.builder().requestTimeout(Duration.ofSeconds(3)).build());

        assertThat(global).isEqualTo(copy);
    }

}
