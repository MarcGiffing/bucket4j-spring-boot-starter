package com.giffing.bucket4j.spring.boot.starter.webflux;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitCheck;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.webflux.config.Bucket4JAutoConfigurationWebfluxFilterBeans;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemDetailResponseTest {

    @Test
    void should_return_customized_problem_detail_on_rejection() {
        var config = new FilterConfiguration<ServerHttpRequest, ServerHttpResponse>();
        config.setUrl(".*");
        config.setProblemDetail(true);
        config.setHttpResponseBody("legacy");
        var rejected = RateLimitResult.builder().consumed(false)
                .nanosToWaitForRefill(Duration.ofSeconds(1).toNanos()).build();
        RateLimitCheck<ServerHttpRequest> check = (params, override) ->
                new RateLimitResultWrapper(CompletableFuture.completedFuture(rejected));
        config.setRateLimitChecks(List.of(check));
        RateLimitResponseCustomizer customizer = (request, result, response) -> {
            assertThat(((ServerHttpRequest) request).getURI().getPath()).isEqualTo("/test");
            assertThat(result).isSameAs(rejected);
            response.setStatus(HttpStatus.FORBIDDEN);
            response.getHeaders().set("Localized", "yes");
            ((ProblemDetail) response.getBody()).setDetail("Bitte warten");
            ((ProblemDetail) response.getBody()).setProperty("reason", "quota");
        };
        WebfluxRateLimitFilter filter;
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RateLimitResponseCustomizer.class, () -> customizer);
            context.register(Bucket4JAutoConfigurationWebfluxFilterBeans.class);
            context.refresh();
            filter = context.getBean(WebfluxRateLimiterFilterFactory.class).create(config);
        }
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/test").build());

        filter.filter(exchange, ignored -> Mono.error(new AssertionError("request should be rejected"))).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange.getResponse().getHeaders().getFirst("Content-Type")).isEqualTo("application/problem+json");
        assertThat(exchange.getResponse().getHeaders().getFirst("Localized")).isEqualTo("yes");
        assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isNotNull();
        var body = new ObjectMapper().readTree(exchange.getResponse().getBodyAsString().block());
        assertThat(body.get("type").asString()).isEqualTo("about:blank");
        assertThat(body.get("status").asInt()).isEqualTo(403);
        assertThat(body.get("detail").asString()).isEqualTo("Bitte warten");
        assertThat(body.get("reason").asString()).isEqualTo("quota");
        assertThat(body.has("properties")).isFalse();
    }

    @Test
    void should_allow_customizer_to_remove_body() {
        var config = new FilterConfiguration<ServerHttpRequest, ServerHttpResponse>();
        config.setUrl(".*");
        config.setProblemDetail(true);
        config.setRateLimitChecks(List.of((params, override) -> new RateLimitResultWrapper(
                CompletableFuture.completedFuture(RateLimitResult.rejectedResult()))));
        var filter = new DefaultWebfluxRateLimitFilter(config, List.of((request, result, response) -> {
            response.setBody(null);
            response.getHeaders().remove("Content-Type");
        }), new ObjectMapper());
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/test").build());

        filter.filter(exchange, ignored -> Mono.error(new AssertionError("request should be rejected"))).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(exchange.getResponse().getHeaders().getContentType()).isNull();
        assertThat(exchange.getResponse().getBodyAsString().block()).isEmpty();
    }
}
