package com.giffing.bucket4j.spring.boot.starter.examples.caffeine;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.exception.NoCacheConfiguredException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FailureAnalyzerRegistrationTest {

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_report_missing_cache_once_with_servlet_and_aop_starters(CapturedOutput output) {
        var application = new SpringApplication(CaffeineApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        assertThatThrownBy(() -> application.run("--bucket4j.cache-provider=missing"))
                .isInstanceOf(NoCacheConfiguredException.class);

        assertThat(output).containsOnlyOnce("No Bucket4j cache configuration found - cache-provider: missing")
                .contains("Please provide a valid cache configuration.");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_explain_missing_cache_provider(CapturedOutput output) {
        var application = new SpringApplication(CaffeineApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        assertThatThrownBy(() -> application.run("--spring.config.location=optional:file:/nonexistent-bucket4j-test.yml"))
                .isInstanceOf(NoCacheConfiguredException.class);

        assertThat(output).contains("Set bucket4j.cache-provider to the desired cache provider.");
    }
}
