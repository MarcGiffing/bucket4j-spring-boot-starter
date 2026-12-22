package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = ReactiveCacheKeyIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.main.web-application-type=reactive",
        "bucket4j.cache-provider=caffeine",
        "bucket4j.filters[0].filter-method=webflux",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=/before",
        "bucket4j.filters[0].rate-limits[0].cache-key=@keyService.username()",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[1].filter-method=webflux",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].url=/after",
        "bucket4j.filters[1].rate-limits[0].cache-key=@keyService.username()",
        "bucket4j.filters[1].rate-limits[0].post-execute-condition=true",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[2].filter-method=webflux",
        "bucket4j.filters[2].cache-name=buckets",
        "bucket4j.filters[2].url=/skip",
        "bucket4j.filters[2].rate-limits[0].cache-key=@keyService.failure()",
        "bucket4j.filters[2].rate-limits[0].skip-condition=true",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[3].filter-method=webflux",
        "bucket4j.filters[3].cache-name=buckets",
        "bucket4j.filters[3].url=/failure",
        "bucket4j.filters[3].rate-limits[0].cache-key=@keyService.failure()",
        "bucket4j.filters[3].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[3].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[3].rate-limits[0].bandwidths[0].unit=minutes"
})
class ReactiveCacheKeyIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void should_use_contextual_reactive_keys_for_independent_buckets() throws Exception {
        assertThat(request("/before", "alice")).isEqualTo(200);
        assertThat(request("/before", "bob")).isEqualTo(200);
        assertThat(request("/before", "alice")).isEqualTo(429);
        assertThat(request("/before", "bob")).isEqualTo(429);
    }

    @Test
    void should_use_contextual_reactive_keys_for_post_checks() throws Exception {
        assertThat(request("/after", "alice")).isEqualTo(200);
        assertThat(request("/after", "bob")).isEqualTo(200);
        assertThat(request("/after", "alice")).isEqualTo(429);
        assertThat(request("/after", "bob")).isEqualTo(429);
    }

    @Test
    void should_not_resolve_key_when_check_is_skipped() throws Exception {
        assertThat(request("/skip", "alice")).isEqualTo(200);
    }

    @Test
    void should_propagate_reactive_key_errors() throws Exception {
        assertThat(request("/failure", "alice")).isEqualTo(500);
    }

    private int request(String path, String user) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("X-User", user).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
        @Bean
        KeyService keyService() {
            return new KeyService();
        }

        @Bean
        @Order(Ordered.HIGHEST_PRECEDENCE)
        WebFilter userContext() {
            return (exchange, chain) -> chain.filter(exchange)
                    .contextWrite(context -> context.put("user", exchange.getRequest().getHeaders().getFirst("X-User")));
        }

        @Bean
        TestController testController() {
            return new TestController();
        }
    }

    public static class KeyService {
        public Mono<String> username() {
            return Mono.deferContextual(context -> Mono.just(context.get("user")));
        }

        public Mono<String> failure() {
            return Mono.error(new IllegalStateException("key should not be evaluated"));
        }
    }

    @RestController
    static class TestController {
        @GetMapping({"/before", "/after", "/skip", "/failure"})
        String test() {
            return "ok";
        }
    }
}
