package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.reactive;

import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Without a response body the filter signals the rejection with an exception which is handled by Spring Boot.
 * This happens e.g. after a filter configuration update without body.
 */
@SpringBootTest(properties = {
        "bucket4j.filters[0].id=reactive-no-body",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].filter-method=webflux",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[0].header-style=both",
        "bucket4j.filters[0].http-response-headers.X-Custom=custom",
        "bucket4j.filters[0].rate-limits[0].cache-key='reactive-no-body-hello'",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes",
})
@DirtiesContext
public class ReactiveRejectedWithoutBodyHeaderTest {

    @Autowired
    ApplicationContext context;

    WebTestClient rest;

    @BeforeEach
    public void setup() {
        var filterConfig = (FilterConfiguration<?, ?>) ReflectionTestUtils.getField(context.getBean("reactive-no-body"), "filterConfig");
        filterConfig.setHttpResponseBody(null);
        this.rest = WebTestClient.bindToApplicationContext(this.context).build();
    }

    @Test
    void should_keep_rate_limit_headers_when_rejected_without_body() {
        rest.get().uri("/hello").exchange().expectStatus().isOk();

        rest.get().uri("/hello").exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueMatches("X-Rate-Limit-Retry-After-Seconds", "\\d+")
                .expectHeader().valueMatches("Retry-After", "[1-9]\\d*")
                .expectHeader().valueEquals("RateLimit-Policy", "\"1-in-60s\";q=1;w=60")
                .expectHeader().valueMatches("RateLimit", "\"1-in-60s\";a=0;w=\\d+")
                .expectHeader().valueEquals("X-Custom", "custom");
    }
}
