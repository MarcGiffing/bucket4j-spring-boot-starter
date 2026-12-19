package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.reactive;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(properties = {
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].filter-method=webflux",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[0].rate-limits[0].cache-key='reactive-header-style-hello'",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].filter-method=webflux",
        "bucket4j.filters[1].url=^(/world).*",
        "bucket4j.filters[1].header-style=both",
        "bucket4j.filters[1].rate-limits[0].cache-key='reactive-header-style-world'",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].id=per-minute",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=2",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes",
})
@DirtiesContext
public class ReactiveRateLimitHeaderStyleTest {

    @Autowired
    ApplicationContext context;

    WebTestClient rest;

    @BeforeEach
    public void setup() {
        this.rest = WebTestClient.bindToApplicationContext(this.context).build();
    }

    @Test
    void should_set_legacy_and_retry_after_headers_by_default() {
        rest.get().uri("/hello").exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Rate-Limit-Remaining", "0")
                .expectHeader().doesNotExist("RateLimit");

        rest.get().uri("/hello").exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueMatches("X-Rate-Limit-Retry-After-Seconds", "\\d+")
                .expectHeader().valueMatches("Retry-After", "[1-9]\\d*");
    }

    @Test
    void should_set_legacy_and_ietf_headers_with_style_both() {
        rest.get().uri("/world").exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Rate-Limit-Remaining", "1")
                .expectHeader().valueEquals("RateLimit-Policy", "\"per-minute\";q=2;w=60")
                .expectHeader().valueMatches("RateLimit", "\"per-minute\";a=1;w=\\d+");
    }
}
