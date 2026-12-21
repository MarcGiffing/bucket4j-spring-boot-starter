package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import io.github.bucket4j.TokensInheritanceStrategy;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;


class Bucket4JConfigurationTest {

    private static Validator validator;

    Bucket4JConfiguration config;

    @BeforeAll
    static void setupValidator() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            validator = factory.getValidator();
        }
    }

    @BeforeEach
    void setup() {
        config = new Bucket4JConfiguration();
    }

    @Test
    void setFilterIdTest() {
        config.setId("id");
        assertEquals("id", config.getId());
        validator.validateProperty(config, "id"); //validate that autoconfigure allows string values
    }

    @Test
    void setFilterIdWithSpacesTest() {
        config.setId(" id ");
        assertEquals("id", config.getId());
        validator.validateProperty(config, "id"); //validate that autoconfigure allows string values
    }

    @Test
    void setFilterIdNullTest() {
        config.setId(null);
        assertNull(config.getId());
        validator.validateProperty(config, "id"); //validate that autoconfigure allows null values
    }

    @Test
    void setFilterIdEmptyStringTest() {
        config.setId("");
        assertNull(config.getId());
    }

    @Test
    void setFilterIdSpacesTest() {
        config.setId(" ");
        assertNull(config.getId());
    }

    @Test
    void serializationTest() throws JacksonException {
        //validate that the config still contains all the same data after serializing and deserializing
        config.setDryRun(true);
        ObjectMapper mapper = new ObjectMapper();
        String serialized = mapper.writeValueAsString(config);
        Bucket4JConfiguration deserialized = mapper.readValue(serialized, Bucket4JConfiguration.class);
        assertThat(config).isEqualTo(deserialized);
    }

    @Test
    void should_keep_proxy_options_after_serialization() throws JacksonException {
        config.setProxy(ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(5)))
                .requestTimeout(Duration.ofSeconds(2))
                .build());

        ObjectMapper mapper = new ObjectMapper();
        String serialized = mapper.writeValueAsString(config);
        Bucket4JConfiguration deserialized = mapper.readValue(serialized, Bucket4JConfiguration.class);

        assertThat(deserialized.getProxy()).isEqualTo(config.getProxy());
        assertThat(deserialized).isEqualTo(config);
    }

    @Test
    void invalidSerializationTest() throws JacksonException {
        config.getRateLimits().add(new RateLimit());
        config.getRateLimits().get(0).setBandwidths(Collections.singletonList(new BandWidth()));
        config.getRateLimits().get(0).getBandwidths().get(0).setCapacity(10);

        ObjectMapper mapper = new ObjectMapper();
        String serialized = mapper.writeValueAsString(config);
        Bucket4JConfiguration deserialized = mapper.readValue(serialized, Bucket4JConfiguration.class);

        //validate that the isEqual fails when a nested object is invalid
        deserialized.getRateLimits().get(0).getBandwidths().get(0).setCapacity(1);
        assertThat(config).isNotEqualTo(deserialized);
    }

    @Test
    void enumRoundTripTest() throws JacksonException {
        config.setHttpStatusCode(HttpStatus.TOO_MANY_REQUESTS);

        ObjectMapper mapper = new ObjectMapper();
        String serialized = mapper.writeValueAsString(config);
        Bucket4JConfiguration deserialized = mapper.readValue(serialized, Bucket4JConfiguration.class);

        assertThat(deserialized.getHttpStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void invalidEnumValueTest() {
        ObjectMapper mapper = new ObjectMapper();

        assertThatThrownBy(() -> mapper.readValue(
                "{\"httpStatusCode\":\"NOT_A_REAL_HTTP_STATUS\"}",
                Bucket4JConfiguration.class))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    void enumValuesRoundTripAcrossAllAnnotatedProperties() {
        ObjectMapper mapper = new ObjectMapper();
        Bucket4JBootProperties properties = new Bucket4JBootProperties();
        properties.setDefaultHttpStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        FilterConfiguration<Object, Object> filter = new FilterConfiguration<>();
        filter.setHttpStatusCode(HttpStatus.FORBIDDEN);
        config.setHttpStatusCode(HttpStatus.TOO_MANY_REQUESTS);

        assertThat(mapper.writeValueAsString(properties)).contains("\"defaultHttpStatusCode\":\"SERVICE_UNAVAILABLE\"");
        assertThat(mapper.readValue(mapper.writeValueAsString(properties), Bucket4JBootProperties.class)
                .getDefaultHttpStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(mapper.readValue(mapper.writeValueAsString(filter), FilterConfiguration.class)
                .getHttpStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(mapper.readValue(mapper.writeValueAsString(config), Bucket4JConfiguration.class)
                .getHttpStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void annotatedEnumAcceptsNullAndRejectsNonStringValues() {
        ObjectMapper mapper = new ObjectMapper();

        assertThat(mapper.readValue("{\"httpStatusCode\":null}", Bucket4JConfiguration.class)
                .getHttpStatusCode()).isNull();
        assertThatThrownBy(() -> mapper.readValue("{\"httpStatusCode\":429}", Bucket4JConfiguration.class))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    void nestedConfigurationRoundTripsWithPredicateAndEnumValues() {
        ObjectMapper mapper = new ObjectMapper();
        config.setFilterMethod(FilterMethod.WEBFLUX);
        config.setStrategy(RateLimitConditionMatchingStrategy.FIRST);
        config.setHttpStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        BandWidth bandwidth = BandWidth.builder().id("bw").capacity(20).time(10)
                .unit(ChronoUnit.SECONDS).refillSpeed(RefillSpeed.INTERVAL).build();
        RateLimit rateLimit = RateLimit.builder()
                .executePredicates(List.of(new ExecutePredicateDefinition("HEADER=X-ROLE,ADMIN")))
                .bandwidths(List.of(bandwidth))
                .tokensInheritanceStrategy(TokensInheritanceStrategy.PROPORTIONALLY)
                .build();
        config.setRateLimits(List.of(rateLimit));

        String json = mapper.writeValueAsString(config);
        Bucket4JConfiguration deserialized = mapper.readValue(json, Bucket4JConfiguration.class);

        assertThat(json).doesNotContain("bucket4JVersionNumber", "urlValid");
        assertThat(deserialized.getFilterMethod()).isEqualTo(FilterMethod.WEBFLUX);
        assertThat(deserialized.getHttpStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(deserialized.getRateLimits().get(0).getBandwidths()).containsExactly(bandwidth);
        assertThat(deserialized.getRateLimits().get(0).getTokensInheritanceStrategy())
                .isEqualTo(TokensInheritanceStrategy.PROPORTIONALLY);
        assertThat(deserialized.getRateLimits().get(0).getExecutePredicates().get(0).getName()).isEqualTo("HEADER");
        assertThat(deserialized.getRateLimits().get(0).getExecutePredicates().get(0).getArgs())
                .containsEntry(ExecutePredicateDefinition.SIMPLE_CONFIG_KEY, "X-ROLE,ADMIN");
    }
}
