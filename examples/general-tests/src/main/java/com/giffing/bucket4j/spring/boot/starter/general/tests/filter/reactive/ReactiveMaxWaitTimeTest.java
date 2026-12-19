package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.reactive;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].filter-method=webflux",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[0].rate-limits[0].cache-key='reactive-max-wait-hello'",
        "bucket4j.filters[0].rate-limits[0].max-wait-time=5s",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=500",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=millis",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].refill-speed=interval",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].filter-method=webflux",
        "bucket4j.filters[1].url=^(/world).*",
        "bucket4j.filters[1].rate-limits[0].cache-key='reactive-max-wait-world'",
        "bucket4j.filters[1].rate-limits[0].max-wait-time=10ms",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes",
})
@DirtiesContext
public class ReactiveMaxWaitTimeTest {

    @Autowired
    ApplicationContext context;

    WebTestClient rest;

    @BeforeEach
    public void setup() {
        this.rest = WebTestClient
                .bindToApplicationContext(this.context)
                .configureClient()
                .responseTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Test
    void should_wait_for_next_token_within_max_wait_time() {
        request("/hello", HttpStatus.OK);
        long start = System.nanoTime();

        request("/hello", HttpStatus.OK);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(100));
    }

    @Test
    void should_reject_when_max_wait_time_is_too_short() {
        request("/world", HttpStatus.OK);

        request("/world", HttpStatus.TOO_MANY_REQUESTS);
    }

    private void request(String url, HttpStatus status) {
        rest.get().uri(url).exchange().expectStatus().isEqualTo(status);
    }
}
