package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.FilterMethod;
import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.MethodProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.MetricTag;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Metrics;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IncompleteConfigurationValidationTest {
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        var configuration = Validation.byDefaultProvider().configure();
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        configuration.constraintValidatorFactory(new ConstraintValidatorFactory() {
            @Override
            public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> type) {
                if (type == Bucket4JConfigurationPredicateNameValidator.class) {
                    return type.cast(new Bucket4JConfigurationPredicateNameValidator(List.of()));
                }
                return defaults.getInstance(type);
            }

            @Override
            public void releaseInstance(ConstraintValidator<?, ?> instance) {
                defaults.releaseInstance(instance);
            }
        });
        factory = configuration.buildValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void nullFilterMethodUrlAndRateLimitsReportPropertyViolations() {
        var filter = new Bucket4JConfiguration();
        filter.setFilterMethod(null);
        filter.setUrl(null);
        filter.setRateLimits(null);

        assertThat(validator.validate(filter)).extracting(v -> v.getPropertyPath().toString())
                .contains("filterMethod", "url", "rateLimits");
    }

    @Test
    void nullFilterMethodWithPredicatesReportsMissingMethod() {
        var filter = new Bucket4JConfiguration();
        filter.setFilterMethod(null);
        var rateLimit = validRateLimit();
        rateLimit.setExecutePredicates(List.of(new ExecutePredicateDefinition("UNKNOWN=value")));
        filter.setRateLimits(List.of(rateLimit));

        assertThat(validator.validate(filter)).extracting(v -> v.getPropertyPath().toString())
                .containsExactly("filterMethod");
    }

    @Test
    void nullNestedObjectsAndListsReportViolations() {
        var filter = new Bucket4JConfiguration();
        var first = new RateLimit();
        first.setExecutePredicates(null);
        first.setSkipPredicates(null);
        first.setBandwidths(null);
        var second = new RateLimit();
        second.setExecutePredicates(Arrays.asList((ExecutePredicateDefinition) null));
        second.setSkipPredicates(Arrays.asList((ExecutePredicateDefinition) null));
        second.setBandwidths(Arrays.asList((BandWidth) null));
        filter.setRateLimits(Arrays.asList(null, first, second));

        assertThat(validator.validate(filter)).extracting(v -> v.getPropertyPath().toString())
                .contains("rateLimits[0].<list element>", "rateLimits[1].executePredicates",
                        "rateLimits[1].skipPredicates", "rateLimits[1].bandwidths",
                        "rateLimits[2].executePredicates[0].<list element>",
                        "rateLimits[2].skipPredicates[0].<list element>",
                        "rateLimits[2].bandwidths[0].<list element>");
    }

    @Test
    void nullPredicateNameReportsViolationWithoutHidingOtherInvalidNames() {
        var unnamed = new ExecutePredicateDefinition("NAME=value");
        unnamed.setName(null);
        var rateLimit = validRateLimit();
        rateLimit.setExecutePredicates(List.of(unnamed, new ExecutePredicateDefinition("UNKNOWN=value")));
        var filter = new Bucket4JConfiguration();
        filter.setRateLimits(List.of(rateLimit));

        var violations = validator.validate(filter);
        assertThat(violations).extracting(v -> v.getPropertyPath().toString())
                .contains("rateLimits[0].executePredicates[0].name");
        assertThat(violations).extracting(v -> v.getMessage()).contains("Invalid predicate name: UNKNOWN");
    }

    @Test
    void nullFilterListsAndElementsReportViolationsWhenCachingEnabled() {
        var properties = new Bucket4JBootProperties();
        properties.setFilterConfigCachingEnabled(true);
        properties.setFilters(null);
        assertThat(validator.validate(properties)).extracting(v -> v.getPropertyPath().toString())
                .contains("filters");

        properties.setFilters(Arrays.asList((Bucket4JConfiguration) null));
        assertThat(validator.validate(properties)).extracting(v -> v.getPropertyPath().toString())
                .contains("filters[0].<list element>");
    }

    @Test
    void missingFilterIdStillFailsWhenCachingIsEnabled() {
        var filter = new Bucket4JConfiguration();
        filter.setRateLimits(List.of(validRateLimit()));
        var properties = new Bucket4JBootProperties();
        properties.setFilterConfigCachingEnabled(true);
        properties.setFilters(Arrays.asList(null, filter));

        assertThat(validator.validate(properties)).extracting(v -> v.getPropertyPath().toString())
                .contains("filters[0].<list element>", "validFilterIds");
    }

    @Test
    void nestedMethodRateLimitAndMetricsTagsAreValidated() {
        var method = new MethodProperties();
        method.setName("test");
        method.setCacheName("buckets");
        var methodRateLimit = new RateLimit();
        methodRateLimit.setBandwidths(null);
        method.setRateLimit(methodRateLimit);

        var properties = new Bucket4JBootProperties();
        properties.setMethods(List.of(method));

        var filter = new Bucket4JConfiguration();
        var metrics = new Metrics();
        metrics.setTags(List.of(new MetricTag()));
        filter.setMetrics(metrics);

        assertThat(validator.validate(properties)).extracting(v -> v.getPropertyPath().toString())
                .contains("methods[0].rateLimit.bandwidths");
        assertThat(validator.validate(filter)).extracting(v -> v.getPropertyPath().toString())
                .contains("metrics.tags[0].expression");
    }

    @Test
    void unsupportedFilterMethodWithPredicateIsReportedAsInvalid() {
        var rateLimit = validRateLimit();
        rateLimit.setSkipPredicates(List.of(new ExecutePredicateDefinition("UNKNOWN=value")));
        var filter = new Bucket4JConfiguration();
        filter.setFilterMethod(FilterMethod.JMS);
        filter.setRateLimits(List.of(rateLimit));

        assertThat(validator.validate(filter)).extracting(v -> v.getMessage())
                .contains("Invalid predicate name: UNKNOWN");
    }

    private static RateLimit validRateLimit() {
        var rateLimit = new RateLimit();
        rateLimit.setBandwidths(List.of(BandWidth.builder().capacity(1).time(1).unit(ChronoUnit.SECONDS).build()));
        return rateLimit;
    }
}
