package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import io.github.bucket4j.TokensInheritanceStrategy;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitTest {

    @Test
    void binds_named_policies_and_references() {
        var source = new MapConfigurationPropertySource(Map.of(
                "bucket4j.policies.free.bandwidths[0].capacity", "10",
                "bucket4j.policies.free.bandwidths[0].time", "1",
                "bucket4j.policies.free.bandwidths[0].unit", "minutes",
                "bucket4j.filters[0].rate-limits[0].policy", "free",
                "bucket4j.methods[0].name", "api",
                "bucket4j.methods[0].cache-name", "buckets",
                "bucket4j.methods[0].rate-limit.policy-expression", "#tier"));
        var properties = new Binder(source).bind("bucket4j", Bindable.of(Bucket4JBootProperties.class)).get();

        assertThat(properties.getPolicies().get("free").getBandwidths().get(0).getCapacity()).isEqualTo(10);
        assertThat(properties.getFilters().get(0).getRateLimits().get(0).getPolicy()).isEqualTo("free");
        assertThat(properties.getMethods().get(0).getRateLimit().getPolicyExpression()).isEqualTo("#tier");
    }

    @Test
    void requires_exactly_one_bandwidth_source() {
        var rateLimit = new RateLimit();
        assertThat(rateLimit.isBandwidthSourceValid()).isFalse();
        rateLimit.setPolicy("free");
        assertThat(rateLimit.isBandwidthSourceValid()).isTrue();
        rateLimit.setPolicyExpression("#tier");
        assertThat(rateLimit.isBandwidthSourceValid()).isFalse();
        rateLimit.setPolicyExpression(null);
        rateLimit.getBandwidths().add(new BandWidth());
        assertThat(rateLimit.isBandwidthSourceValid()).isFalse();
        rateLimit.setPolicy(" ");
        assertThat(rateLimit.isBandwidthSourceValid()).isFalse();
    }

    @Test
    void disallows_dynamic_policy_with_post_execution() {
        var rateLimit = RateLimit.builder().policyExpression("#tier").postExecuteCondition("true").build();
        assertThat(rateLimit.isPolicyPostExecuteValid()).isFalse();
        rateLimit.setPolicyExpression(null);
        rateLimit.setPolicy("free");
        assertThat(rateLimit.isPolicyPostExecuteValid()).isTrue();
    }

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
    void copy_separates_execute_and_skip_predicate_names_from_original() {
        RateLimit original = populatedRateLimit();
        RateLimit copy = original.copy();

        assertThat(copy.getExecutePredicates().get(0)).isEqualTo(original.getExecutePredicates().get(0))
                .isNotSameAs(original.getExecutePredicates().get(0));
        assertThat(copy.getSkipPredicates().get(0)).isEqualTo(original.getSkipPredicates().get(0))
                .isNotSameAs(original.getSkipPredicates().get(0));
        copy.getExecutePredicates().get(0).setName("COPY_EXECUTE");
        copy.getSkipPredicates().get(0).setName("COPY_SKIP");

        assertThat(original.getExecutePredicates().get(0).getName()).isEqualTo("HEADER");
        assertThat(original.getSkipPredicates().get(0).getName()).isEqualTo("HEADER");
    }

    @Test
    void copy_separates_execute_and_skip_predicate_arguments_from_original() {
        RateLimit original = populatedRateLimit();
        RateLimit copy = original.copy();

        assertThat(copy.getExecutePredicates().get(0).getArgs())
                .isEqualTo(original.getExecutePredicates().get(0).getArgs())
                .isNotSameAs(original.getExecutePredicates().get(0).getArgs());
        assertThat(copy.getSkipPredicates().get(0).getArgs())
                .isEqualTo(original.getSkipPredicates().get(0).getArgs())
                .isNotSameAs(original.getSkipPredicates().get(0).getArgs());
        copy.getExecutePredicates().get(0).getArgs().put("header", "copy");
        copy.getSkipPredicates().get(0).setArgs(Map.of("path", "/copy"));

        assertThat(original.getExecutePredicates().get(0).getArgs())
                .containsExactlyEntriesOf(Map.of(ExecutePredicateDefinition.SIMPLE_CONFIG_KEY, "base-execute"));
        assertThat(original.getSkipPredicates().get(0).getArgs())
                .containsExactlyEntriesOf(Map.of(ExecutePredicateDefinition.SIMPLE_CONFIG_KEY, "base-skip"));
        original.getExecutePredicates().get(0).getArgs().put("original", "value");
        assertThat(copy.getExecutePredicates().get(0).getArgs()).doesNotContainKey("original");
    }

    @Test
    void copy_preserves_custom_predicate_names_and_ordered_arguments() {
        var predicate = new ExecutePredicateDefinition("HEADER=initial");
        predicate.setName("name=with=equals");
        predicate.getArgs().clear();
        predicate.getArgs().put("first", "one");
        predicate.getArgs().put("second", "two");
        var original = RateLimit.builder().executePredicates(List.of(predicate)).build();

        var copiedPredicate = original.copy().getExecutePredicates().get(0);

        assertThat(copiedPredicate).isEqualTo(predicate).isNotSameAs(predicate);
        assertThat(copiedPredicate.getArgs().keySet()).containsExactly("first", "second");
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
