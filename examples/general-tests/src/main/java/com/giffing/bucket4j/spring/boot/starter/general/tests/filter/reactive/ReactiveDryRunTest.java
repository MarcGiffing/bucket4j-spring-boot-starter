package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.reactive;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = ReactiveTestApplication.class, properties = {
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].filter-method=webflux",
        "bucket4j.filters[0].url=^(/hello)$",
        "bucket4j.filters[0].dry-run=true",
        "bucket4j.filters[0].rate-limits[0].cache-key='dry-run'",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=hours"
})
@DirtiesContext
class ReactiveDryRunTest {

    @Autowired
    private ApplicationContext context;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).configureClient().build();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_allow_rejected_requests_and_log_dry_run(CapturedOutput output) {
        client.get().uri("/hello").exchange().expectStatus().isOk();
        client.get().uri("/hello").exchange().expectStatus().isOk();

        assertThat(output).contains("dry-run; rate limit would reject request; filter:^(/hello)$");
    }
}
