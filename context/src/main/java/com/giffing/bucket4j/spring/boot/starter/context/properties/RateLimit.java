package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitOverride;
import com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations.ValidBandWidthIds;
import com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations.ValidMaxWaitTime;
import io.github.bucket4j.TokensInheritanceStrategy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.io.Serializable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@ValidBandWidthIds
@ValidMaxWaitTime
public class RateLimit implements Serializable {

    /**
     * SpEl condition to check if the rate limit should be executed. If null there is no check.
     */
    private String executeCondition;

    /**
     * If you provide a post execution condition. The incoming check only estimates the
     * token consumption. It will not consume a token. This check is based on the response
     * to decide if the token should be consumed or not.
     *
     *
     */
    private String postExecuteCondition;

    @NotNull
    @Builder.Default
    private List<@NotNull @Valid ExecutePredicateDefinition> executePredicates = new ArrayList<>();

    /**
     * SpEl condition to check if the rate-limit should apply. If null there is no check.
     */
    private String skipCondition;

    @NotNull
    @Builder.Default
    private List<@NotNull @Valid ExecutePredicateDefinition> skipPredicates = new ArrayList<>();

    /**
     * SPEL expression to dynamic evaluate filter key
     */
    @NotBlank
    @Builder.Default
    private String cacheKey = "1";

    /**
     * The number of tokens that should be consumed
     */
    @NotNull
    @Min(1)
    @Builder.Default
    private Integer numTokens = 1;

    @NotEmpty
    @Builder.Default
    private List<@NotNull @Valid BandWidth> bandwidths = new ArrayList<>();

    /**
     * The token inheritance strategy to use when replacing the configuration of a bucket
     */
    @NotNull
    @Builder.Default
    private TokensInheritanceStrategy tokensInheritanceStrategy = TokensInheritanceStrategy.RESET;

    /**
     * The maximum time a request waits for the required tokens before it is rejected.
     * If null the request is rejected immediately. Can't be combined with {@link #postExecuteCondition}.
     */
    private Duration maxWaitTime;

    public RateLimit copy() {
        return toBuilder()
                .executePredicates(new ArrayList<>(executePredicates.stream()
                        .map(ExecutePredicateDefinition::copy).toList()))
                .skipPredicates(new ArrayList<>(skipPredicates.stream()
                        .map(ExecutePredicateDefinition::copy).toList()))
                .bandwidths(bandwidths.stream()
                        .map(bandWidth -> bandWidth.toBuilder().build())
                        .toList())
                .build();
    }

    public void applyOverride(RateLimitOverride override) {
        if (override == null) {
            return;
        }
        if (override.executeCondition() != null && !override.executeCondition().isEmpty())
            setExecuteCondition(override.executeCondition());
        if (override.skipCondition() != null && !override.skipCondition().isEmpty())
            setSkipCondition(override.skipCondition());
        if (override.cacheKey() != null && !override.cacheKey().isEmpty())
            setCacheKey(override.cacheKey());
    }

}