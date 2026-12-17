package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitTest {

    @Test
    void buildersPreserveNoArgsDefaultsAndUseSeparateLists() {
        RateLimit built = RateLimit.builder().build();
        RateLimit another = RateLimit.builder().build();

        assertThat(built).isEqualTo(new RateLimit());
        assertThat(BandWidth.builder().build()).isEqualTo(new BandWidth());
        built.getExecutePredicates().add(new ExecutePredicateDefinition("HEADER=value"));
        built.getSkipPredicates().add(new ExecutePredicateDefinition("HEADER=value"));
        built.getBandwidths().add(new BandWidth());
        assertThat(another.getExecutePredicates()).isEmpty();
        assertThat(another.getSkipPredicates()).isEmpty();
        assertThat(another.getBandwidths()).isEmpty();
    }

    @Test
    void bandwidthBuilderNormalizesIdsAndCopiesAllFields() {
        BandWidth bandwidth = BandWidth.builder()
                .id(" id ")
                .id(" ")
                .capacity(10)
                .refillCapacity(5L)
                .time(2)
                .unit(ChronoUnit.SECONDS)
                .initialCapacity(3L)
                .refillSpeed(RefillSpeed.INTERVAL)
                .build();

        BandWidth copy = bandwidth.toBuilder().build();

        assertThat(bandwidth.getId()).isEqualTo("id");
        assertThat(BandWidth.builder().id(null).build().getId()).isNull();
        assertThat(copy).isEqualTo(bandwidth).isNotSameAs(bandwidth);
    }

    @Test
    void copyDoesNotShareBandwidthObjects() {
        BandWidth originalBandwidth = new BandWidth();
        originalBandwidth.setId("original");
        RateLimit original = new RateLimit();
        original.setBandwidths(new ArrayList<>(List.of(originalBandwidth)));

        RateLimit copy = original.copy();
        copy.getBandwidths().get(0).setId("copy");

        assertThat(original.getBandwidths().get(0).getId()).isEqualTo("original");
    }

    @Test
    void copyPreservesFieldsAndSeparatesPredicateLists() {
        RateLimit original = RateLimit.builder()
                .executeCondition("true")
                .postExecuteCondition("false")
                .executePredicates(new ArrayList<>(List.of(new ExecutePredicateDefinition("HEADER=one"))))
                .skipCondition("false")
                .skipPredicates(new ArrayList<>(List.of(new ExecutePredicateDefinition("HEADER=two"))))
                .cacheKey("'key'")
                .numTokens(2)
                .bandwidths(new ArrayList<>(List.of(BandWidth.builder().capacity(10).build())))
                .tokensInheritanceStrategy(TokensInheritanceStrategy.RESET)
                .build();

        RateLimit copy = original.copy();

        assertThat(copy).isEqualTo(original).isNotSameAs(original);
        assertThat(copy.getExecutePredicates()).isNotSameAs(original.getExecutePredicates());
        assertThat(copy.getSkipPredicates()).isNotSameAs(original.getSkipPredicates());
        assertThat(copy.getBandwidths()).isNotSameAs(original.getBandwidths());
        copy.getExecutePredicates().clear();
        copy.getSkipPredicates().clear();
        assertThat(original.getExecutePredicates()).hasSize(1);
        assertThat(original.getSkipPredicates()).hasSize(1);
    }

    @Test
    void nullOverrideDoesNotChangeBaseConfiguration() {
        RateLimit base = new RateLimit();
        base.setCacheKey("base-key");
        base.setNumTokens(10);
        base.setPostExecuteCondition("true");
        base.setTokensInheritanceStrategy(TokensInheritanceStrategy.RESET);

        base.applyOverride(null);

        assertThat(base.getCacheKey()).isEqualTo("base-key");
        assertThat(base.getNumTokens()).isEqualTo(10);
        assertThat(base.getPostExecuteCondition()).isEqualTo("true");
        assertThat(base.getTokensInheritanceStrategy()).isEqualTo(TokensInheritanceStrategy.RESET);
    }

    @Test
    void nonEmptyOverrideOnlyReplacesSupportedFields() {
        RateLimit base = populatedRateLimit();
        RateLimit expected = base.copy();
        RateLimitOverride override = RateLimitOverride.builder()
                .executeCondition("override-execute")
                .skipCondition("override-skip")
                .cacheKey("'override'")
                .build();
        expected.setExecuteCondition("override-execute");
        expected.setSkipCondition("override-skip");
        expected.setCacheKey("'override'");
        base.applyOverride(override);
        assertThat(base).isEqualTo(expected);
    }

    @Test
    void nullOverrideFieldsPreserveBaseValues() {
        RateLimit base = populatedRateLimit();
        RateLimit expected = base.copy();
        RateLimitOverride override = RateLimitOverride.builder().build();

        base.applyOverride(override);

        assertThat(base).isEqualTo(expected);
    }

    @Test
    void emptyStringsPreserveBaseValues() {
        RateLimit base = populatedRateLimit();
        RateLimit expected = base.copy();
        RateLimitOverride override = RateLimitOverride.builder()
                .executeCondition("")
                .skipCondition("")
                .cacheKey("")
                .build();

        base.applyOverride(override);

        assertThat(base).isEqualTo(expected);
    }

    @Test
    void cacheKeyCanExplicitlyBeSetToDefaultExpression() {
        RateLimit base = populatedRateLimit();

        base.applyOverride(RateLimitOverride.builder().cacheKey("1").build());

        assertThat(base.getCacheKey()).isEqualTo("1");
        assertThat(base.getNumTokens()).isEqualTo(10);
        assertThat(base.getTokensInheritanceStrategy()).isEqualTo(TokensInheritanceStrategy.PROPORTIONALLY);
    }

    private static RateLimit populatedRateLimit() {
        return RateLimit.builder()
                .executeCondition("base-execute")
                .postExecuteCondition("base-post")
                .executePredicates(List.of(new ExecutePredicateDefinition("HEADER=base-execute")))
                .skipCondition("base-skip")
                .skipPredicates(List.of(new ExecutePredicateDefinition("HEADER=base-skip")))
                .cacheKey("'base'")
                .numTokens(10)
                .bandwidths(List.of(BandWidth.builder().capacity(10).build()))
                .tokensInheritanceStrategy(TokensInheritanceStrategy.PROPORTIONALLY)
                .build();
    }
}
