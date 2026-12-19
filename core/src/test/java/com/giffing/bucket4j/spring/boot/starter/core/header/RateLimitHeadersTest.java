package com.giffing.bucket4j.spring.boot.starter.core.header;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitPolicy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitHeadersTest {

    private static final List<RateLimitPolicy> POLICIES = List.of(
            new RateLimitPolicy("burst", 10, Duration.ofMinutes(1)));

    private static final RateLimitResult CONSUMED = RateLimitResult.builder()
            .consumed(true)
            .remainingTokens(4)
            .nanosToWaitForReset(Duration.ofMillis(30_500).toNanos())
            .policies(POLICIES)
            .build();

    private static final RateLimitResult REJECTED = RateLimitResult.builder()
            .consumed(false)
            .remainingTokens(0)
            .nanosToWaitForRefill(Duration.ofMillis(1_500).toNanos())
            .nanosToWaitForReset(Duration.ofSeconds(60).toNanos())
            .policies(POLICIES)
            .build();

    @Test
    void should_return_only_remaining_header_for_consumed_legacy_style() {
        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.LEGACY, CONSUMED))
                .containsExactly(Map.entry("X-Rate-Limit-Remaining", "4"));
    }

    @Test
    void should_return_retry_after_headers_for_rejected_legacy_style() {
        assertThat(RateLimitHeaders.forRejected(RateLimitHeaderStyle.LEGACY, REJECTED))
                .containsExactly(
                        Map.entry("X-Rate-Limit-Retry-After-Seconds", "1"),
                        Map.entry("Retry-After", "2"));
    }

    @Test
    void should_return_ietf_headers_for_consumed_ietf_style() {
        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.IETF, CONSUMED))
                .containsExactly(
                        Map.entry("RateLimit-Policy", "\"burst\";q=10;w=60"),
                        Map.entry("RateLimit", "\"burst\";a=4;w=31"));
    }

    @Test
    void should_omit_rate_limit_field_for_multiple_bandwidths() {
        var result = CONSUMED.toBuilder()
                .policies(List.of(
                        new RateLimitPolicy("burst", 10, Duration.ofMinutes(1)),
                        new RateLimitPolicy("100-in-86400s", 100, Duration.ofDays(1))))
                .build();

        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.IETF, result))
                .containsExactly(
                        Map.entry("RateLimit-Policy", "\"burst\";q=10;w=60, \"100-in-86400s\";q=100;w=86400"));
    }

    @Test
    void should_return_all_headers_for_rejected_both_style() {
        assertThat(RateLimitHeaders.forRejected(RateLimitHeaderStyle.BOTH, REJECTED))
                .containsExactly(
                        Map.entry("X-Rate-Limit-Retry-After-Seconds", "1"),
                        Map.entry("Retry-After", "2"),
                        Map.entry("RateLimit-Policy", "\"burst\";q=10;w=60"),
                        Map.entry("RateLimit", "\"burst\";a=0;w=60"));
    }

    @Test
    void should_return_no_headers_for_none_style() {
        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.NONE, CONSUMED)).isEmpty();
        assertThat(RateLimitHeaders.forRejected(RateLimitHeaderStyle.NONE, REJECTED)).isEmpty();
    }

    @Test
    void should_omit_ietf_headers_without_policies() {
        var withoutPolicies = CONSUMED.toBuilder().policies(List.of()).build();

        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.IETF, withoutPolicies)).isEmpty();
    }

    @Test
    void should_omit_retry_after_and_windows_if_unknown() {
        var result = RateLimitResult.builder()
                .consumed(false)
                .policies(List.of(new RateLimitPolicy("fast", 5, Duration.ofMillis(500))))
                .build();

        assertThat(RateLimitHeaders.forRejected(RateLimitHeaderStyle.BOTH, result))
                .containsExactly(
                        Map.entry("X-Rate-Limit-Retry-After-Seconds", "0"),
                        Map.entry("RateLimit-Policy", "\"fast\";q=5"),
                        Map.entry("RateLimit", "\"fast\";a=0"));
    }

    @Test
    void should_not_overflow_retry_after_if_tokens_can_never_be_consumed() {
        var result = RateLimitResult.builder().consumed(false).nanosToWaitForRefill(Long.MAX_VALUE).build();

        assertThat(RateLimitHeaders.forRejected(RateLimitHeaderStyle.IETF, result))
                .containsEntry("Retry-After", String.valueOf(Long.MAX_VALUE / 1_000_000_000L + 1));
    }

    @Test
    void should_escape_policy_names_as_structured_field_strings() {
        var result = CONSUMED.toBuilder()
                .policies(List.of(new RateLimitPolicy("a\"b\\cä", 1, Duration.ofSeconds(1))))
                .build();

        assertThat(RateLimitHeaders.forConsumed(RateLimitHeaderStyle.IETF, result))
                .containsEntry("RateLimit-Policy", "\"a\\\"b\\\\c\";q=1;w=1");
    }
}
