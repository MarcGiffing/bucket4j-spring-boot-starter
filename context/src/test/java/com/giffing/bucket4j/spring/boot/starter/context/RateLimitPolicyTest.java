package com.giffing.bucket4j.spring.boot.starter.context;

import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitPolicyTest {

    @Test
    void should_use_bandwidth_id_or_generate_name_from_capacity_and_window() {
        var policies = RateLimitPolicy.of(List.of(
                bandwidth("burst", 10, 1, ChronoUnit.MINUTES),
                bandwidth(null, 100, 1, ChronoUnit.DAYS),
                bandwidth(null, 5, 500, ChronoUnit.MILLIS)));

        assertThat(policies).containsExactly(
                new RateLimitPolicy("burst", 10, Duration.ofMinutes(1)),
                new RateLimitPolicy("100-in-86400s", 100, Duration.ofDays(1)),
                new RateLimitPolicy("5-in-500ms", 5, Duration.ofMillis(500)));
    }

    @Test
    void should_make_duplicated_names_unique_ignoring_case() {
        var policies = RateLimitPolicy.of(List.of(
                bandwidth(null, 10, 60, ChronoUnit.SECONDS),
                bandwidth(null, 10, 1, ChronoUnit.MINUTES),
                bandwidth("Burst", 1, 1, ChronoUnit.SECONDS),
                bandwidth("burst", 2, 1, ChronoUnit.SECONDS)));

        assertThat(policies).extracting(RateLimitPolicy::name)
                .containsExactly("10-in-60s", "10-in-60s-2", "Burst", "burst-2");
    }

    @Test
    void should_remove_non_ascii_characters_before_making_names_unique() {
        var policies = RateLimitPolicy.of(List.of(
                bandwidth("foo", 1, 1, ChronoUnit.SECONDS),
                bandwidth("fooä", 2, 1, ChronoUnit.SECONDS),
                bandwidth("ä", 3, 1, ChronoUnit.SECONDS)));

        assertThat(policies).extracting(RateLimitPolicy::name)
                .containsExactly("foo", "foo-2", "3-in-1s");
    }

    @Test
    void should_use_refill_capacity_as_quota_when_it_differs_from_capacity() {
        var bandwidth = BandWidth.builder().capacity(100).refillCapacity(10L).time(1).unit(ChronoUnit.MINUTES).build();

        assertThat(RateLimitPolicy.of(List.of(bandwidth)))
                .containsExactly(new RateLimitPolicy("10-in-60s", 10, Duration.ofMinutes(1)));
    }

    private static BandWidth bandwidth(String id, long capacity, long time, ChronoUnit unit) {
        return BandWidth.builder().id(id).capacity(capacity).time(time).unit(unit).build();
    }
}
