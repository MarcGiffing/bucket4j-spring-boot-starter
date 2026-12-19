package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricBucketListener;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.TokensInheritanceStrategy;
import lombok.Builder;
import lombok.NonNull;

import java.time.Duration;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Supplier;

/**
 * Describes a single token consumption of {@link ProxyManagerWrapper#tryConsumeAndReturnRemaining(ConsumeRequest)}.
 *
 * @param key                  the evaluated cache key of the bucket
 * @param bucket               the configuration of the bucket
 * @param numTokens            the number of tokens to consume
 * @param estimation           only estimates the consumption and consumes the tokens only if they can't be consumed
 * @param maxWait              optional, waits for the tokens instead of rejecting immediately
 * @param metricBucketListener listener which records the metrics of the bucket
 */
@Builder
public record ConsumeRequest(
        @NonNull String key,
        @NonNull BucketDefinition bucket,
        int numTokens,
        boolean estimation,
        MaxWait maxWait,
        @NonNull MetricBucketListener metricBucketListener) {

    public ConsumeRequest {
        if (estimation && maxWait != null) {
            throw new IllegalArgumentException("An estimation can't be combined with a max wait time");
        }
    }

    /**
     * @param configuration             the configuration which is used to create the bucket
     * @param configVersion             the version of the configuration to replace the configuration of existing buckets
     * @param tokensInheritanceStrategy the strategy to replace the configuration of existing buckets
     */
    public record BucketDefinition(
            @NonNull BucketConfiguration configuration,
            long configVersion,
            @NonNull TokensInheritanceStrategy tokensInheritanceStrategy) {
    }

    /**
     * @param duration  the maximum time to wait for the tokens
     * @param scheduler provides the scheduler to wait non-blocking in asynchronous mode
     */
    public record MaxWait(
            @NonNull Duration duration,
            @NonNull Supplier<ScheduledExecutorService> scheduler) {
    }
}
