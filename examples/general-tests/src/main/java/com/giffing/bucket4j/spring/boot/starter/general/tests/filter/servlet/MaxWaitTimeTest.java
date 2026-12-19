package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet.MockMvcHelper.blockedWebRequestDueToRateLimit;
import static com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet.MockMvcHelper.webRequestWithStatus;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[0].rate-limits[0].cache-key='servlet-max-wait-hello'",
        "bucket4j.filters[0].rate-limits[0].max-wait-time=5s",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=500",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=millis",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].refill-speed=interval",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].url=^(/world).*",
        "bucket4j.filters[1].rate-limits[0].cache-key='servlet-max-wait-world'",
        "bucket4j.filters[1].rate-limits[0].max-wait-time=10ms",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes",
})
@AutoConfigureMockMvc
@DirtiesContext
public class MaxWaitTimeTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void should_wait_for_next_token_within_max_wait_time() {
        webRequestWithStatus(mockMvc, "/hello", HttpStatus.OK, 0);
        long start = System.nanoTime();

        webRequestWithStatus(mockMvc, "/hello", HttpStatus.OK, 0);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(100));
    }

    @Test
    void should_reject_when_max_wait_time_is_too_short() throws Exception {
        webRequestWithStatus(mockMvc, "/world", HttpStatus.OK, 0);

        blockedWebRequestDueToRateLimit(mockMvc, "/world");
    }
}
