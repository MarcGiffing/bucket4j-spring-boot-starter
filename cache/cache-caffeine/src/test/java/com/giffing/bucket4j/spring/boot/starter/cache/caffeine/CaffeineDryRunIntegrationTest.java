package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = CaffeineDryRunIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bucket4j.cache-provider=caffeine",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=/test",
        "bucket4j.filters[0].dry-run=true",
        "bucket4j.filters[0].rate-limits[0].cache-key=1",
        "bucket4j.filters[0].rate-limits[0].post-execute-condition=true",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=hours"
})
class CaffeineDryRunIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private Counts counts;

    @Test
    void should_consume_and_count_rejections_without_blocking_requests() throws Exception {
        var client = HttpClient.newHttpClient();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/test")).GET().build();

        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).body()).isEqualTo("ok");
        var rejected = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(rejected.statusCode()).isEqualTo(200);
        assertThat(rejected.body()).isEqualTo("ok");
        assertThat(rejected.headers().firstValue("Retry-After")).isEmpty();
        assertThat(counts.consumed).hasValue(1);
        assertThat(counts.rejected).hasValue(1);
    }

    static class Counts {
        final AtomicLong consumed = new AtomicLong();
        final AtomicLong rejected = new AtomicLong();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
        @Bean
        TestController testController() {
            return new TestController();
        }

        @Bean
        Counts counts() {
            return new Counts();
        }

        @Bean
        MetricHandler metricHandler(Counts counts) {
            return (type, name, increment, tags) -> {
                if (type == MetricType.CONSUMED_COUNTER) {
                    counts.consumed.addAndGet(increment);
                } else if (type == MetricType.REJECTED_COUNTER) {
                    counts.rejected.addAndGet(increment);
                }
            };
        }
    }

    @RestController
    static class TestController {
        @GetMapping("/test")
        String test() {
            return "ok";
        }
    }
}
