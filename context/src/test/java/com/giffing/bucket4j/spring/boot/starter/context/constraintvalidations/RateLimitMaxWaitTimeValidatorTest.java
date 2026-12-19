package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitMaxWaitTimeValidatorTest {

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

    @Test
    void should_accept_positive_max_wait_time() {
        assertThat(validator.validate(rateLimit(Duration.ofMillis(500), null))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void should_reject_max_wait_time_which_is_not_positive(long millis) {
        assertThat(validator.validate(rateLimit(Duration.ofMillis(millis), null)))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("maxWaitTime");
    }

    @Test
    void should_reject_max_wait_time_with_post_execute_condition() {
        assertThat(validator.validate(rateLimit(Duration.ofMillis(500), "true")))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("maxWaitTime");
    }

    private static RateLimit rateLimit(Duration maxWaitTime, String postExecuteCondition) {
        return RateLimit.builder()
                .maxWaitTime(maxWaitTime)
                .postExecuteCondition(postExecuteCondition)
                .bandwidths(List.of(BandWidth.builder().capacity(10).time(1).unit(ChronoUnit.MINUTES).build()))
                .build();
    }
}
