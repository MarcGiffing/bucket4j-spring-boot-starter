package com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.NestedExceptionUtils;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

public class AsyncMethodStartupFailureTest {

    @Test
    void should_fail_startup_when_async_cache_resolver_is_missing() {
        var exception = assertStartupFails(properties());

        assertStartupFailureIsReported(exception, "Asynchronous method-level @RateLimiting requires starter-async-aop "
                + "and an AsyncCacheResolver");
    }

    @Test
    void should_fail_startup_when_async_aop_aspect_is_missing() {
        var properties = properties();
        properties.put("test.async-cache-resolver", "true");

        var exception = assertStartupFails(properties);

        assertStartupFailureIsReported(exception, "Asynchronous method-level @RateLimiting requires starter-async-aop "
                + "and an AsyncCacheResolver");
    }

    @Test
    void should_fail_startup_when_sync_method_is_missing_sync_aop_aspect() {
        var properties = properties();
        properties.put("test.async-cache-resolver", "true");
        properties.put("test.synchronous-method", "true");
        properties.put("test.async-method", "false");

        var exception = assertStartupFails(properties);

        assertStartupFailureIsReported(exception, "Synchronous method-level @RateLimiting requires starter-aop "
                + "and a SyncCacheResolver");
    }

    private static Exception assertStartupFails(Properties properties) {
        var application = new SpringApplication(AsyncMethodStartupFailureTestApplication.class);
        application.setDefaultProperties(properties);
        return assertThrows(Exception.class, application::run);
    }

    private static void assertStartupFailureIsReported(Exception exception, String expectedMessage) {
        var cause = NestedExceptionUtils.getMostSpecificCause(exception);
        assertInstanceOf(IllegalStateException.class, cause);
        assertTrue(cause.getMessage().contains(expectedMessage));
    }

    private static Properties properties() {
        Properties properties = new Properties();
        properties.put("spring.main.web-application-type", "none");
        properties.put("bucket4j.enabled", "true");
        properties.put("bucket4j.cache-provider", "does-not-exist");
        properties.put("bucket4j.methods[0].name", "async-startup-failure");
        properties.put("bucket4j.methods[0].cache-name", "buckets");
        properties.put("bucket4j.methods[0].rate-limit.bandwidths[0].capacity", "1");
        properties.put("bucket4j.methods[0].rate-limit.bandwidths[0].time", "1");
        properties.put("bucket4j.methods[0].rate-limit.bandwidths[0].unit", "hours");
        return properties;
    }
}
