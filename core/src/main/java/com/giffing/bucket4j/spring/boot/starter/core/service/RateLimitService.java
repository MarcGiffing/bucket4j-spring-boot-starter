package com.giffing.bucket4j.spring.boot.starter.core.service;


import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricBucketListener;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricTagResult;
import com.giffing.bucket4j.spring.boot.starter.context.properties.*;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ConsumeRequest;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ExecutePredicateInstantiationException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConfigurationBuilder;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Mono;

import java.lang.reflect.InvocationTargetException;
import java.time.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Slf4j
public class RateLimitService {

    private final ExpressionService expressionService;

    /**
     * Clock to calculate the next aligned refill of {@link RefillSpeed#INTERVAL_ALIGNED} bandwidths.
     */
    @Setter(AccessLevel.PACKAGE)
    private Clock clock = Clock.systemUTC();

    /**
     * Provides the scheduler which is used to wait non-blocking for tokens ({@link RateLimit#getMaxWaitTime()})
     * in asynchronous mode. It's only requested if needed.
     */
    @Setter
    @NonNull
    private Supplier<ScheduledExecutorService> maxWaitScheduler = () -> {
        throw new IllegalStateException("No ScheduledExecutorService for max-wait-time configured");
    };

    @Builder
    @Data
    public static class RateLimitConfig<R> {
        @NonNull
        private List<RateLimit> rateLimits;
        @NonNull
        private List<MetricHandler> metricHandlers;
        @NonNull
        private Map<String, ExecutePredicate<R>> executePredicates;
        @NonNull
        private String cacheName;
        @NonNull
        private ProxyManagerWrapper proxyWrapper;
        @NonNull
        private BiFunction<RateLimit, ExpressionParams<R>, String> keyFunction;
        @NonNull
        private Metrics metrics;
        private long configVersion;
        private String reactiveKeyUrl;
        @NonNull
        @Builder.Default
        private CacheErrorStrategy onCacheError = CacheErrorStrategy.THROW;
    }

    @Builder
    @Data
    public static class RateLimitConfigresult<R, P> {
        private List<RateLimitCheck<R>> rateLimitChecks;
        private List<PostRateLimitCheck<R, P>> postRateLimitChecks;
    }

    public <R, P> RateLimitConfigresult<R, P> configureRateLimit(RateLimitConfig<R> rateLimitConfig) {


        var executePredicates = rateLimitConfig.getExecutePredicates();


        List<RateLimitCheck<R>> rateLimitChecks = new ArrayList<>();
        List<PostRateLimitCheck<R, P>> postRateLimitChecks = new ArrayList<>();
        rateLimitConfig.getRateLimits().forEach(rl -> {
            log.debug("RL: {}", rl.toString());
            var bucketConfiguration = createBucketConfigurationSupplier(rl);
            var executionPredicate = prepareExecutionPredicates(rl, executePredicates);
            var skipPredicate = prepareSkipPredicates(rl, executePredicates);
            var policies = RateLimitPolicy.of(rl.getBandwidths());

            RateLimitCheck<R> rlc = (expressionParams, overridableRateLimit) -> {

                var rlToUse = rl.copy();
                rlToUse.applyOverride(overridableRateLimit);

                var skipRateLimit = performSkipRateLimitCheck(rlToUse, executionPredicate, skipPredicate, expressionParams);
                boolean isEstimation = rlToUse.getPostExecuteCondition() != null;
                RateLimitResultWrapper rateLimitResultWrapper = null;
                if (!skipRateLimit) {

                    rateLimitResultWrapper = withPolicies(
                            tryConsume(rateLimitConfig, expressionParams, rlToUse, isEstimation, bucketConfiguration, false),
                            policies);
                }
                return rateLimitResultWrapper;
            };
            if (rateLimitConfig.getReactiveKeyUrl() == null) {
                rateLimitChecks.add(rlc);
            } else {
                rateLimitChecks.add(new ReactiveRateLimitCheck<>() {
                    @Override
                    public RateLimitResultWrapper rateLimit(ExpressionParams<R> params, RateLimitOverride override) {
                        return rlc.rateLimit(params, override);
                    }

                    @Override
                    public Mono<RateLimitResultWrapper> rateLimitReactive(ExpressionParams<R> params, RateLimitOverride override) {
                        return Mono.defer(() -> {
                            var effective = rl.copy();
                            effective.applyOverride(override);
                            if (performSkipRateLimitCheck(effective, executionPredicate, skipPredicate, params)) {
                                return Mono.empty();
                            }
                            return reactiveKey(rateLimitConfig.getReactiveKeyUrl(), effective, params)
                                    .flatMap(key -> Mono.justOrEmpty(withPolicies(
                                            tryConsume(rateLimitConfig, params, effective,
                                                    effective.getPostExecuteCondition() != null, bucketConfiguration, false, key),
                                            policies)));
                        });
                    }
                });
            }


            if (rl.getPostExecuteCondition() != null) {
                log.debug("PRL: {}", rl);
                PostRateLimitCheck<R, P> postRlc = (expressionParams, response, override) -> {
                    var rlToUse = rl.copy();
                    rlToUse.applyOverride(override);
                    var skipRateLimit = performPostSkipRateLimitCheck(rlToUse,
                            executionPredicate,
                            skipPredicate,
                            expressionParams,
                            response);
                    boolean isEstimation = false;
                    RateLimitResultWrapper rateLimitResultWrapper = null;
                    if (!skipRateLimit) {
                        rateLimitResultWrapper = tryConsume(rateLimitConfig, expressionParams, rlToUse, isEstimation, bucketConfiguration, true);
                    }
                    return rateLimitResultWrapper;
                };
                if (rateLimitConfig.getReactiveKeyUrl() == null) {
                    postRateLimitChecks.add(postRlc);
                } else {
                    postRateLimitChecks.add(new ReactivePostRateLimitCheck<>() {
                        @Override
                        public RateLimitResultWrapper rateLimit(ExpressionParams<R> params, P response, RateLimitOverride override) {
                            return postRlc.rateLimit(params, response, override);
                        }

                        @Override
                        public Mono<RateLimitResultWrapper> rateLimitReactive(ExpressionParams<R> params, P response, RateLimitOverride override) {
                            return Mono.defer(() -> {
                                var effective = rl.copy();
                                effective.applyOverride(override);
                                if (performPostSkipRateLimitCheck(effective, executionPredicate, skipPredicate, params, response)) {
                                    return Mono.empty();
                                }
                                return reactiveKey(rateLimitConfig.getReactiveKeyUrl(), effective, params)
                                        .flatMap(key -> Mono.justOrEmpty(tryConsume(rateLimitConfig, params, effective,
                                                false, bucketConfiguration, true, key)));
                            });
                        }
                    });
                }

            }
        });

        return new RateLimitConfigresult<>(rateLimitChecks, postRateLimitChecks);
    }

    /**
     * Adds the quota policies of the rate limit to the result (used for the IETF RateLimit headers).
     */
    private static RateLimitResultWrapper withPolicies(RateLimitResultWrapper wrapper, List<RateLimitPolicy> policies) {
        if (wrapper == null || policies.isEmpty()) {
            return wrapper;
        }
        if (wrapper.isSynchronous()) {
            return new RateLimitResultWrapper(wrapper.getRateLimitResult().toBuilder().policies(policies).build());
        }
        return new RateLimitResultWrapper(wrapper.getRateLimitResultCompletableFuture()
                .thenApply(result -> result == null ? null : result.toBuilder().policies(policies).build()));
    }

    private <R> RateLimitResultWrapper tryConsume(RateLimitConfig<R> rateLimitConfig, ExpressionParams<R> expressionParams, RateLimit rlToUse, boolean isEstimation, Supplier<BucketConfiguration> bucketConfigurationSupplier, boolean postCheck) {
        var key = rateLimitConfig.getKeyFunction().apply(rlToUse, expressionParams);
        return tryConsume(rateLimitConfig, expressionParams, rlToUse, isEstimation, bucketConfigurationSupplier, postCheck, key);
    }

    private <R> RateLimitResultWrapper tryConsume(RateLimitConfig<R> rateLimitConfig, ExpressionParams<R> expressionParams, RateLimit rlToUse, boolean isEstimation, Supplier<BucketConfiguration> bucketConfigurationSupplier, boolean postCheck, String key) {
        RateLimitResultWrapper rateLimitResultWrapper;
        var metricHandlers = rateLimitConfig.getMetricHandlers();
        var cacheName = rateLimitConfig.getCacheName();
        var metrics = rateLimitConfig.getMetrics();
        var proxyWrapper = rateLimitConfig.getProxyWrapper();
        var configVersion = rateLimitConfig.getConfigVersion();
        var bucketConfiguration = bucketConfigurationSupplier.get();

        var metricBucketListener = createMetricListener(cacheName, metrics, metricHandlers, expressionParams);
        // waiting is only possible on the consumption of the pre check without estimation (validated by @ValidMaxWaitTime)
        var maxWaitTime = isEstimation || postCheck ? null : rlToUse.getMaxWaitTime();
        log.debug("try-and-consume;key:{};tokens:{};maxWaitTime:{}", key, rlToUse.getNumTokens(), maxWaitTime);
        var request = ConsumeRequest.builder()
                .key(key)
                .bucket(new ConsumeRequest.BucketDefinition(bucketConfiguration, configVersion, rlToUse.getTokensInheritanceStrategy()))
                .numTokens(rlToUse.getNumTokens())
                .estimation(isEstimation)
                .maxWait(maxWaitTime != null ? new ConsumeRequest.MaxWait(maxWaitTime, maxWaitScheduler) : null)
                .metricBucketListener(metricBucketListener)
                .build();
        try {
            rateLimitResultWrapper = proxyWrapper.tryConsumeAndReturnRemaining(request);
        } catch (RuntimeException e) {
            var fallback = handleCacheError(rateLimitConfig, metricBucketListener, postCheck, e);
            return fallback.isSkipped() ? null : new RateLimitResultWrapper(fallback);
        }

        if (rateLimitResultWrapper != null && !rateLimitResultWrapper.isSynchronous()) {
            var future = rateLimitResultWrapper.getRateLimitResultCompletableFuture();
            if (rateLimitConfig.getOnCacheError() == CacheErrorStrategy.THROW) {
                // only observes the error, the original future (and its exception) is returned unchanged
                future.whenComplete((result, e) -> {
                    if (e != null) {
                        handleCacheError(rateLimitConfig, metricBucketListener, postCheck, e);
                    }
                });
            } else {
                rateLimitResultWrapper = new RateLimitResultWrapper(future.exceptionally(
                        e -> handleCacheError(rateLimitConfig, metricBucketListener, postCheck, e)));
            }
        }
        return rateLimitResultWrapper;
    }

    private <R> Mono<String> reactiveKey(String url, RateLimit rateLimit, ExpressionParams<R> params) {
        return expressionService.parseReactiveString(rateLimit.getCacheKey(), params)
                .defaultIfEmpty("null")
                .map(value -> url + "-" + value);
    }

    /**
     * Creates the bucket configuration once. Bandwidths with {@link RefillSpeed#INTERVAL_ALIGNED} need the next
     * refill time in the future (required by the adaptive initial tokens), therefore their configuration is
     * recalculated as soon as the next refill time has passed.
     */
    private Supplier<BucketConfiguration> createBucketConfigurationSupplier(RateLimit rl) {
        var initial = prepareBucket4jConfigurationBuilder(rl, clock.instant()).build();
        if (rl.getBandwidths().stream().noneMatch(b -> b.getRefillSpeed() == RefillSpeed.INTERVAL_ALIGNED)) {
            return () -> initial;
        }
        var cached = new AtomicReference<>(new AlignedBucketConfiguration(initial, nextRefill(initial)));
        return () -> {
            var current = cached.get();
            var now = clock.instant();
            if (now.toEpochMilli() >= current.validUntilMillis()) {
                var configuration = prepareBucket4jConfigurationBuilder(rl, now).build();
                current = new AlignedBucketConfiguration(configuration, nextRefill(configuration));
                cached.set(current);
            }
            return current.configuration();
        };
    }

    private record AlignedBucketConfiguration(BucketConfiguration configuration, long validUntilMillis) {
    }

    private static long nextRefill(BucketConfiguration configuration) {
        return Arrays.stream(configuration.getBandwidths())
                .filter(Bandwidth::isIntervallyAligned)
                .mapToLong(Bandwidth::getTimeOfFirstRefillMillis)
                .min()
                .orElse(Long.MAX_VALUE);
    }

    /**
     * Calculates the first refill after {@code now} on the grid which starts at {@code timeOfFirstRefill}
     * (default 00:00) of the current day in {@code zone} (default UTC) and repeats every {@code refillPeriod}.
     */
    static Instant nextAlignedRefill(BandWidth bandWidth, Duration refillPeriod, Instant now) {
        var zone = bandWidth.getZone() != null ? bandWidth.getZone() : ZoneOffset.UTC;
        var timeOfFirstRefill = bandWidth.getTimeOfFirstRefill() != null ? bandWidth.getTimeOfFirstRefill() : LocalTime.MIDNIGHT;
        var anchor = LocalDate.ofInstant(now, zone).atTime(timeOfFirstRefill).atZone(zone).toInstant();
        long elapsedPeriods = Math.floorDiv(Duration.between(anchor, now).toNanos(), refillPeriod.toNanos());
        return anchor.plus(refillPeriod.multipliedBy(elapsedPeriods + 1));
    }

    /**
     * Logs and counts the cache error and returns the fallback result of the configured {@link CacheErrorStrategy}.
     * A post rate limit check can't reject the already executed request, therefore it's always skipped.
     *
     * @throws RuntimeException the original error if the strategy is {@link CacheErrorStrategy#THROW}
     */
    private <R> RateLimitResult handleCacheError(RateLimitConfig<R> rateLimitConfig, MetricBucketListener metricBucketListener, boolean postCheck, Throwable error) {
        var cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        var strategy = rateLimitConfig.getOnCacheError();
        log.warn("rate-limit-cache-error;cache:{};on-cache-error:{};post-check:{};error:{}",
                rateLimitConfig.getCacheName(), strategy, postCheck, cause.toString());
        log.debug("rate-limit-cache-error", cause);
        try {
            metricBucketListener.onCacheError();
        } catch (RuntimeException metricError) {
            log.warn("rate-limit-cache-error-metric-failed;error:{}", metricError.toString());
        }
        return switch (strategy) {
            case THROW -> {
                if (error instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                if (error instanceof Error javaError) {
                    throw javaError;
                }
                throw new CompletionException(error);
            }
            case ALLOW -> RateLimitResult.skippedResult();
            case DENY -> postCheck ? RateLimitResult.skippedResult() : RateLimitResult.rejectedResult();
        };
    }


    private <R, P> boolean performPostSkipRateLimitCheck(RateLimit rl,
                                                         Predicate<R> executionPredicate,
                                                         Predicate<R> skipPredicate,
                                                         ExpressionParams<R> expressionParams,
                                                         P response
    ) {
        var skipRateLimit = performSkipRateLimitCheck(
                rl, executionPredicate,
                skipPredicate, expressionParams);

        if (!skipRateLimit && rl.getPostExecuteCondition() != null) {
            Condition<P> condition = exp -> expressionService.parseBoolean(rl.getPostExecuteCondition(), exp);
            skipRateLimit = !condition.evaluate(new ExpressionParams<>(response).addParams(expressionParams.getParams()));
            log.debug("skip-rate-limit - post-execute-condition: {}", skipRateLimit);
        }

        return skipRateLimit;
    }

    private <R> boolean performSkipRateLimitCheck(RateLimit rl,
                                                  Predicate<R> executionPredicate,
                                                  Predicate<R> skipPredicate,
                                                  ExpressionParams<R> expressionParams) {
        boolean skipRateLimit = false;
        if (rl.getSkipCondition() != null) {
            Condition<R> expresison = exp -> expressionService.parseBoolean(rl.getSkipCondition(), exp);
            skipRateLimit = expresison.evaluate(expressionParams);
            log.debug("skip-rate-limit - skip-condition: {}", skipRateLimit);
        }

        if (!skipRateLimit) {
            skipRateLimit = skipPredicate.test(expressionParams.getRootObject());
            log.debug("skip-rate-limit - skip-predicates: {}", skipRateLimit);
        }

        if (!skipRateLimit && rl.getExecuteCondition() != null) {
            Condition<R> condition = exp -> expressionService.parseBoolean(rl.getExecuteCondition(), exp);
            skipRateLimit = !condition.evaluate(expressionParams);
            log.debug("skip-rate-limit - execute-condition: {}", skipRateLimit);
        }

        if (!skipRateLimit) {
            skipRateLimit = !executionPredicate.test(expressionParams.getRootObject());
            log.debug("skip-rate-limit - execute-predicates: {}", skipRateLimit);
        }
        return skipRateLimit;
    }

    public <R> List<MetricTagResult> getMetricTagResults(ExpressionParams<R> expressionParams, Metrics metrics) {
        return metrics
                .getTags()
                .stream()
                .map(metricMetaTag -> {
                    var value = expressionService.parseString(metricMetaTag.getExpression(), expressionParams);
                    return new MetricTagResult(metricMetaTag.getKey(), value, metricMetaTag.getTypes());
                }).toList();
    }

    /**
     * Creates the key filter lambda which is responsible to decide how the rate limit will be performed. The key
     * is the unique identifier like an IP address or a username.
     *
     * @param url       is used to generated a unique cache key
     * @param rateLimit the {@link RateLimit} configuration which holds the skip condition string
     * @return should not been null. If no filter key type is matching a plain 1 is returned so that all requests uses the same key.
     */
    public <R> KeyFilter<R> getKeyFilter(String url, RateLimit rateLimit) {
        return expressionParams -> {
            String value = expressionService.parseString(rateLimit.getCacheKey(), expressionParams);
            return url + "-" + value;
        };
    }


    private ConfigurationBuilder prepareBucket4jConfigurationBuilder(RateLimit rl, Instant now) {
        var configBuilder = BucketConfiguration.builder();
        for (BandWidth bandWidth : rl.getBandwidths()) {
            long capacity = bandWidth.getCapacity();
            long refillCapacity = bandWidth.getRefillCapacity() != null ? bandWidth.getRefillCapacity() : bandWidth.getCapacity();
            var refillPeriod = Duration.of(bandWidth.getTime(), bandWidth.getUnit());
            var bucket4jBandWidth = switch (bandWidth.getRefillSpeed()) {
                case GREEDY ->
                        Bandwidth.builder().capacity(capacity).refillGreedy(refillCapacity, refillPeriod).id(bandWidth.getId());
                case INTERVAL ->
                        Bandwidth.builder().capacity(capacity).refillIntervally(refillCapacity, refillPeriod).id(bandWidth.getId());
                case INTERVAL_ALIGNED -> {
                    var timeOfFirstRefill = nextAlignedRefill(bandWidth, refillPeriod, now);
                    var refillStage = Bandwidth.builder().capacity(capacity);
                    yield (bandWidth.isAdaptiveInitialTokens()
                            ? refillStage.refillIntervallyAlignedWithAdaptiveInitialTokens(refillCapacity, refillPeriod, timeOfFirstRefill)
                            : refillStage.refillIntervallyAligned(refillCapacity, refillPeriod, timeOfFirstRefill))
                            .id(bandWidth.getId());
                }
            };

            if (bandWidth.getInitialCapacity() != null) {
                bucket4jBandWidth = bucket4jBandWidth.initialTokens(bandWidth.getInitialCapacity());
            }
            configBuilder = configBuilder.addLimit(bucket4jBandWidth.build());
        }
        return configBuilder;
    }

    private <R> MetricBucketListener createMetricListener(String cacheName,
                                                          Metrics metrics,
                                                          List<MetricHandler> metricHandlers,
                                                          ExpressionParams<R> expressionParams) {

        var metricTagResults = getMetricTags(metrics, expressionParams);
        return new MetricBucketListener(
                cacheName,
                metricHandlers,
                metrics.getTypes(),
                metricTagResults);
    }

    private <R> List<MetricTagResult> getMetricTags(
            Metrics metrics,
            ExpressionParams<R> expressionParams) {

        return getMetricTagResults(expressionParams, metrics);
    }

    public void addDefaultMetricTags(Bucket4JBootProperties properties, Bucket4JConfiguration filter) {
        if (!properties.getDefaultMetricTags().isEmpty()) {
            var metricTags = filter.getMetrics().getTags();
            var filterMetricTagKeys = metricTags
                    .stream()
                    .map(MetricTag::getKey)
                    .collect(Collectors.toSet());
            properties.getDefaultMetricTags().forEach(defaultTag -> {
                if (!filterMetricTagKeys.contains(defaultTag.getKey())) {
                    metricTags.add(defaultTag);
                }
            });
        }
    }

    private <R> Predicate<R> prepareExecutionPredicates(RateLimit rl, Map<String, ExecutePredicate<R>> executePredicates) {
        return rl.getExecutePredicates()
                .stream()
                .map(p -> createPredicate(p, executePredicates))
                .reduce(Predicate::and)
                .orElseGet(() -> p -> true);
    }

    private <R> Predicate<R> prepareSkipPredicates(RateLimit rl, Map<String, ExecutePredicate<R>> executePredicates) {
        return rl.getSkipPredicates()
                .stream()
                .map(p -> createPredicate(p, executePredicates))
                .reduce(Predicate::and)
                .orElseGet(() -> p -> false);
    }

    protected <R> Predicate<R> createPredicate(ExecutePredicateDefinition pd, Map<String, ExecutePredicate<R>> executePredicates) {
        var predicate = executePredicates.getOrDefault(pd.getName(), null);
        log.debug("create-predicate;name:{};value:{}", pd.getName(), pd.getArgs());
        if (predicate == null) {
            throw new ExecutePredicateInstantiationException(pd.getName(), null);
        }
        try {
            @SuppressWarnings("unchecked")
            ExecutePredicate<R> newPredicateInstance = predicate.getClass().getDeclaredConstructor().newInstance();
            return newPredicateInstance.init(pd.getArgs());
        } catch (InvocationTargetException e) {
            throw new ExecutePredicateInstantiationException(pd.getName(), predicate.getClass(), e.getCause());
        } catch (InstantiationException | IllegalAccessException | IllegalArgumentException
                 | NoSuchMethodException | SecurityException e) {
            throw new ExecutePredicateInstantiationException(pd.getName(), predicate.getClass(), e);
        }
    }

    public static long getRemainingLimit(Long remaining, RateLimitResult rateLimitResult) {
        if (rateLimitResult != null && (remaining == null || rateLimitResult.getRemainingTokens() < remaining)) {
            remaining = rateLimitResult.getRemainingTokens();
        }
        return remaining;
    }

}
