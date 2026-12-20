package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.Bucket4jConfigurationHolder;
import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicate;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricBucketListener;
import com.giffing.bucket4j.spring.boot.starter.context.qualifier.Servlet;
import com.giffing.bucket4j.spring.boot.starter.context.qualifier.Webflux;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ConsumeRequest;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = CaffeineMixedIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bucket4j.cache-provider=caffeine",
        "bucket4j.filter-configuration-cache.enabled=true",
        "bucket4j.filters[0].id=servlet-filter",
        "bucket4j.filters[0].filter-method=servlet",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=/test",
        "bucket4j.filters[0].rate-limits[0].cache-key=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[1].id=webflux-filter",
        "bucket4j.filters[1].filter-method=webflux",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].url=/reactive",
        "bucket4j.filters[1].rate-limits[0].cache-key=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes"
})
class CaffeineMixedIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    @Servlet
    private Bucket4jConfigurationHolder servletHolder;

    @Autowired
    @Webflux
    private Bucket4jConfigurationHolder webfluxHolder;

    @Autowired
    private AsyncCacheResolver asyncResolver;

    @Autowired
    private List<ExecutePredicate<ServerHttpRequest>> webfluxPredicates;

    @Test
    void should_start_both_starters_and_share_bucket_state() throws Exception {
        assertThat(servletHolder).isNotSameAs(webfluxHolder);
        assertThat(servletHolder.getFilterConfiguration()).extracting("id").containsExactly("servlet-filter");
        assertThat(webfluxHolder.getFilterConfiguration()).extracting("id").containsExactly("webflux-filter");
        assertThat(webfluxPredicates).hasSize(4);

        var client = HttpClient.newHttpClient();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/test")).GET().build();
        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);

        var configuration = BucketConfiguration.builder()
                .addLimit(limit -> limit.capacity(1).refillGreedy(1, Duration.ofMinutes(1)))
                .build();
        var consume = ConsumeRequest.builder()
                .key("/test-1")
                .bucket(new ConsumeRequest.BucketDefinition(configuration, 100000000001L, TokensInheritanceStrategy.RESET))
                .numTokens(1)
                .metricBucketListener(new MetricBucketListener("test", List.of(), List.of(), List.of()))
                .build();
        var result = asyncResolver.resolve("buckets").tryConsumeAndReturnRemaining(consume)
                .getRateLimitResultCompletableFuture().orTimeout(2, TimeUnit.SECONDS).join();
        assertThat(result.isConsumed()).isFalse();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
        @Bean
        TestController testController() {
            return new TestController();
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
