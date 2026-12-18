package com.giffing.bucket4j.spring.boot.starter.general.tests.filter;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import io.github.bucket4j.Bucket;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import static com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy.ALL;
import static com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy.FIRST;
import static org.assertj.core.api.Assertions.assertThat;

public abstract class FilterStrategyContract {

    @Test
    void first_uses_only_the_first_matching_rule() throws Exception {
        var rules = List.of(new Rule(false, 2), new Rule(true, 1), new Rule(true, 0));

        assertThat(filter(FIRST, rules)).isEqualTo(HttpStatus.NO_CONTENT.value());
        assertThat(rules).extracting(Rule::remainingTokens).containsExactly(2L, 0L, 0L);
    }

    @Test
    void first_does_not_fall_back_when_the_first_matching_rule_denies() throws Exception {
        var rules = List.of(new Rule(false, 2), new Rule(true, 0), new Rule(true, 1));

        assertThat(filter(FIRST, rules)).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(rules).extracting(Rule::remainingTokens).containsExactly(2L, 0L, 1L);
    }

    @Test
    void all_consumes_from_every_matching_rule_when_none_deny() throws Exception {
        var rules = List.of(new Rule(true, 1), new Rule(false, 2), new Rule(true, 2));

        assertThat(filter(ALL, rules)).isEqualTo(HttpStatus.NO_CONTENT.value());
        assertThat(rules).extracting(Rule::remainingTokens).containsExactly(0L, 2L, 1L);
    }

    @Test
    void all_stops_at_the_first_denial_without_refunding_earlier_rules() throws Exception {
        var rules = List.of(new Rule(true, 1), new Rule(true, 0), new Rule(true, 2));

        assertThat(filter(ALL, rules)).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(rules).extracting(Rule::remainingTokens).containsExactly(0L, 0L, 2L);
    }

    protected abstract int filter(RateLimitConditionMatchingStrategy strategy, List<Rule> rules) throws Exception;

    protected static <R, P> FilterConfiguration<R, P> configuration(RateLimitConditionMatchingStrategy strategy,
            List<Rule> rules, Function<RateLimitResult, RateLimitResultWrapper> wrap) {
        var config = new FilterConfiguration<R, P>();
        config.setUrl("/test");
        config.setStrategy(strategy);
        config.setHttpContentType("text/plain");
        config.setHttpResponseBody("Too many requests");
        for (var rule : rules) {
            config.addRateLimitCheck((params, override) -> rule.applies() ? wrap.apply(rule.consume()) : null);
        }
        return config;
    }

    protected record Rule(boolean applies, Bucket bucket) {
        Rule(boolean applies, long tokens) {
            this(applies, Bucket.builder()
                    .addLimit(limit -> limit.capacity(10).refillIntervally(10, Duration.ofHours(1)).initialTokens(tokens))
                    .build());
        }

        RateLimitResult consume() {
            var probe = bucket.tryConsumeAndReturnRemaining(1);
            return RateLimitResult.builder()
                    .consumed(probe.isConsumed())
                    .remainingTokens(probe.getRemainingTokens())
                    .build();
        }

        long remainingTokens() {
            return bucket.getAvailableTokens();
        }
    }
}
