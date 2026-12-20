package com.giffing.bucket4j.spring.boot.starter.cache.caffeine;

import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@SpringBootTest(classes = CaffeineServletIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bucket4j.cache-provider=caffeine",
        "bucket4j.filter-configuration-cache.enabled=true",
        "bucket4j.filters[0].id=test-filter",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=/test",
        "bucket4j.filters[0].rate-limits[0].cache-key=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes"
})
class CaffeineServletIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private CacheManager<String, Bucket4JConfiguration> configCacheManager;

    @Test
    void should_apply_rate_limit_and_dynamic_updates_using_native_caffeine_cache() throws Exception {
        var client = HttpClient.newHttpClient();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/test")).GET().build();

        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(429);

        var oldConfig = configCacheManager.getValue("test-filter");
        var rejectedConfig = configCacheManager.getValue("test-filter");
        rejectedConfig.setMinorVersion(rejectedConfig.getMinorVersion() + 1);
        rejectedConfig.setHttpStatusCode(HttpStatus.FORBIDDEN);
        rejectedConfig.setProxy(ProxyManagerProperties.builder()
                .expiration(new ProxyManagerProperties.Expiration(ExpirationStrategy.FIXED_TTL, Duration.ofMinutes(1)))
                .build());
        assertThatThrownBy(() -> configCacheManager.setValue("test-filter", rejectedConfig))
                .isInstanceOf(ProxyManagerConfigurationException.class);
        assertThat(configCacheManager.getValue("test-filter")).isEqualTo(oldConfig);
        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(429);

        var updatedConfig = new Bucket4JConfiguration();
        updatedConfig.setId(oldConfig.getId());
        updatedConfig.setCacheName(oldConfig.getCacheName());
        updatedConfig.setUrl(oldConfig.getUrl());
        updatedConfig.setRateLimits(oldConfig.getRateLimits());
        updatedConfig.setMinorVersion(oldConfig.getMinorVersion() + 1);
        updatedConfig.setHttpStatusCode(HttpStatus.FORBIDDEN);
        configCacheManager.setValue("test-filter", updatedConfig);

        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403));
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
