package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import org.junit.jupiter.api.Test;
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

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = NamedPolicyIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bucket4j.cache-provider=caffeine",
        "bucket4j.policies.free.bandwidths[0].capacity=1",
        "bucket4j.policies.free.bandwidths[0].time=1",
        "bucket4j.policies.free.bandwidths[0].unit=minutes",
        "bucket4j.policies.pro.bandwidths[0].capacity=2",
        "bucket4j.policies.pro.bandwidths[0].time=1",
        "bucket4j.policies.pro.bandwidths[0].unit=minutes",
        "bucket4j.filters[0].url=/tier",
        "bucket4j.filters[0].rate-limits[0].cache-key=getHeader('X-User')",
        "bucket4j.filters[0].rate-limits[0].policy-expression=getHeader('X-Tier')",
        "bucket4j.filters[1].url=/fixed",
        "bucket4j.filters[1].rate-limits[0].policy=free"
})
class NamedPolicyIntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    void applies_static_and_selected_policies_to_real_requests() throws Exception {
        var client = HttpClient.newHttpClient();
        assertThat(request(client, "/tier", "free")).isEqualTo(200);
        assertThat(request(client, "/tier", "free")).isEqualTo(429);
        assertThat(request(client, "/tier", "pro")).isEqualTo(200);
        assertThat(request(client, "/tier", "pro")).isEqualTo(200);
        assertThat(request(client, "/tier", "pro")).isEqualTo(429);
        assertThat(request(client, "/fixed", "free")).isEqualTo(200);
        assertThat(request(client, "/fixed", "free")).isEqualTo(429);
    }

    private int request(HttpClient client, String path, String tier) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("X-User", "alice").header("X-Tier", tier).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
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
        @GetMapping({"/tier", "/fixed"})
        String test() {
            return "ok";
        }
    }
}
