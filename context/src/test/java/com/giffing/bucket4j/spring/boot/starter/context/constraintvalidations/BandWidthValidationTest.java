package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import io.github.bucket4j.Bandwidth;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.*;

class BandWidthValidationTest {
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void set_up() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tear_down() {
        factory.close();
    }

    @ParameterizedTest
    @EnumSource(RefillSpeed.class)
    void should_reject_refill_rate_above_one_token_per_nanosecond(RefillSpeed speed) {
        var bandwidth = bandwidth(speed, 1, ChronoUnit.NANOS, 1, 2L);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .contains("refillCapacity");
        assertThatThrownBy(() -> build(bandwidth)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @EnumSource(RefillSpeed.class)
    void should_validate_default_refill_capacity_against_period(RefillSpeed speed) {
        var bandwidth = bandwidth(speed, 1, ChronoUnit.NANOS, 2, null);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .containsExactly("capacity");
        assertThatThrownBy(() -> build(bandwidth)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void should_report_invalid_capacity_without_a_secondary_refill_rate_error() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, 1, ChronoUnit.NANOS, 0, 2L);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .containsExactly("capacity");
    }

    @Test
    void should_report_invalid_explicit_refill_capacity_without_a_secondary_rate_error() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, 1, ChronoUnit.NANOS, 2, 0L);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .containsExactly("refillCapacity");
    }

    @ParameterizedTest
    @EnumSource(RefillSpeed.class)
    void should_accept_refill_rate_at_bucket4j_boundary(RefillSpeed speed) {
        var bandwidth = bandwidth(speed, 1, ChronoUnit.NANOS, 2, 1L);
        assertThat(validator.validate(bandwidth)).isEmpty();
        assertThatCode(() -> build(bandwidth)).doesNotThrowAnyException();
    }

    @Test
    void should_reject_duration_that_exceeds_long_nanoseconds() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, Long.MAX_VALUE / 1_000_000 + 1,
                ChronoUnit.MILLIS, 1, null);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .contains("time");
        assertThatThrownBy(() -> build(bandwidth)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void should_reject_duration_that_overflows_during_construction() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, Long.MAX_VALUE, ChronoUnit.DAYS, 1, null);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .contains("time");
        assertThatThrownBy(() -> build(bandwidth)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void should_accept_maximum_refill_period_in_nanoseconds() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, Long.MAX_VALUE, ChronoUnit.NANOS, 1, null);
        assertThat(validator.validate(bandwidth)).isEmpty();
        assertThatCode(() -> build(bandwidth)).doesNotThrowAnyException();
    }

    @Test
    void should_allow_initial_tokens_above_capacity_when_bucket4j_accepts_them() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, 1, ChronoUnit.SECONDS, 1, null);
        bandwidth.setInitialCapacity(2L);
        assertThat(validator.validate(bandwidth)).isEmpty();
        assertThatCode(() -> build(bandwidth)).doesNotThrowAnyException();
    }

    @Test
    void should_report_field_constraints_without_secondary_refill_errors() {
        var bandwidth = bandwidth(RefillSpeed.GREEDY, 0, null, 0, 0L);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .contains("time", "unit", "capacity", "refillCapacity")
                .doesNotContain("");
    }

    @Test
    void should_accept_aligned_refill_options() {
        var bandwidth = bandwidth(RefillSpeed.INTERVAL_ALIGNED, 1, ChronoUnit.DAYS, 100, null);
        bandwidth.setTimeOfFirstRefill(LocalTime.MIDNIGHT);
        bandwidth.setZone(ZoneId.of("Europe/Berlin"));
        bandwidth.setAdaptiveInitialTokens(true);
        assertThat(validator.validate(bandwidth)).isEmpty();
    }

    @Test
    void should_reject_aligned_refill_options_without_aligned_refill_speed() {
        var bandwidth = bandwidth(RefillSpeed.INTERVAL, 1, ChronoUnit.DAYS, 100, null);
        bandwidth.setTimeOfFirstRefill(LocalTime.MIDNIGHT);
        bandwidth.setZone(ZoneId.of("Europe/Berlin"));
        bandwidth.setAdaptiveInitialTokens(true);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder("timeOfFirstRefill", "zone", "adaptiveInitialTokens");
    }

    @Test
    void should_reject_initial_capacity_with_adaptive_initial_tokens() {
        var bandwidth = bandwidth(RefillSpeed.INTERVAL_ALIGNED, 1, ChronoUnit.DAYS, 100, null);
        bandwidth.setAdaptiveInitialTokens(true);
        bandwidth.setInitialCapacity(10L);
        assertThat(validator.validate(bandwidth)).extracting(v -> v.getPropertyPath().toString())
                .containsExactly("initialCapacity");
    }

    private static BandWidth bandwidth(RefillSpeed speed, long time, ChronoUnit unit, long capacity, Long refill) {
        return BandWidth.builder().refillSpeed(speed).time(time).unit(unit)
                .capacity(capacity).refillCapacity(refill).build();
    }

    private static Bandwidth build(BandWidth bandwidth) {
        long refill = bandwidth.getRefillCapacity() == null ? bandwidth.getCapacity() : bandwidth.getRefillCapacity();
        var period = Duration.of(bandwidth.getTime(), bandwidth.getUnit());
        var builder = switch (bandwidth.getRefillSpeed()) {
            case GREEDY -> Bandwidth.builder().capacity(bandwidth.getCapacity()).refillGreedy(refill, period);
            case INTERVAL -> Bandwidth.builder().capacity(bandwidth.getCapacity()).refillIntervally(refill, period);
            case INTERVAL_ALIGNED -> Bandwidth.builder().capacity(bandwidth.getCapacity()).refillIntervallyAligned(refill, period, Instant.now());
        };
        if (bandwidth.getInitialCapacity() != null) {
            builder.initialTokens(bandwidth.getInitialCapacity());
        }
        return builder.build();
    }
}
