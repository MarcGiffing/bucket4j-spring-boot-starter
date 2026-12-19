package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.exception.ProxyManagerConfigurationException;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.EstimationProbe;
import io.github.bucket4j.VerboseResult;
import io.github.bucket4j.distributed.AsyncBucketProxy;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
public abstract class AbstractCacheResolverTemplate<T> {

    private final Map<ProxyManagerKey, AbstractProxyManager<T>> proxyManagers = new ConcurrentHashMap<>();

    public ProxyManagerWrapper resolve(String cacheName) {
        return resolve(cacheName, null);
    }

    /**
     * Resolves the {@link ProxyManagerWrapper} for the given cache with the given ProxyManager options.
     * The ProxyManager is created once per combination of cache name and options.
     */
    public ProxyManagerWrapper resolve(String cacheName, ProxyManagerProperties proxyProperties) {
        var effectiveProperties = ProxyManagerProperties.merge(null, proxyProperties);
        AbstractProxyManager<T> proxyManager = proxyManagers.computeIfAbsent(
                new ProxyManagerKey(cacheName, effectiveProperties),
                key -> createProxyManager(cacheName, effectiveProperties));
        return request -> consume(proxyManager, request);
    }

    private RateLimitResultWrapper consume(AbstractProxyManager<T> proxyManager, ConsumeRequest request) {
        var numTokens = request.numTokens();
        var maxWait = request.maxWait();
        log.debug("execute-rate-limit;async:{};key:{};numTokens:{};estimate:{};maxWait:{}",
                isAsync(), request.key(), numTokens, request.estimation(), maxWait);
        if (isAsync()) {
            CompletableFuture<RateLimitResult> result;
            try {
                AsyncBucketProxy bucket = getAsyncBucketProxy(request, proxyManager);
                if (maxWait != null) {
                    result = bucket.asScheduler().asVerbose()
                            .tryConsume(numTokens, maxWait.duration(), maxWait.scheduler().get())
                            .thenApply(verboseResult -> mapToRateLimitResult(verboseResult, numTokens));
                } else if (request.estimation()) {
                    result = getAsyncEstimatedRateLimit(numTokens, bucket);
                } else {
                    result = getAsyncRateLimit(numTokens, bucket);
                }
                // the future is completed by an I/O thread of the cache client (e.g. Lettuce event loop) or by the
                // max-wait scheduler. The completion is moved to another thread to prevent the downstream processing
                // (e.g. the WebFlux handler) from blocking these threads. Unlike thenApplyAsync, whenCompleteAsync also
                // moves failures. Callbacks attached after completion run on the attaching (request) thread, as usual.
                result = result.whenCompleteAsync((rateLimitResult, throwable) -> {
                });
            } catch (RuntimeException e) {
                result = CompletableFuture.failedFuture(e);
            }
            return new RateLimitResultWrapper(result);
        } else {
            Bucket bucket = getSyncBucket(request, proxyManager);
            if (maxWait != null) {
                return getSyncRateLimitWithWait(numTokens, bucket, maxWait.duration());
            } else if (request.estimation()) {
                return getSyncEstimatedRateLimit(numTokens, bucket);
            } else {
                return getSyncRateLimit(numTokens, bucket);
            }
        }
    }

    public abstract T castStringToCacheKey(String key);

    public abstract boolean isAsync();

    /**
     * Returns the Bucket4j builder of the ProxyManager for the given cache. The ProxyManager options
     * ({@code bucket4j.proxy}) are applied to the builder before the ProxyManager is built.
     * <p>
     * Implementations should override this method instead of {@link #getProxyManager(String)}.
     *
     * @return the builder or null if the implementation only overrides {@link #getProxyManager(String)}
     */
    protected AbstractProxyManagerBuilder<T, ? extends AbstractProxyManager<T>, ?> getProxyManagerBuilder(String cacheName) {
        return null;
    }

    /**
     * Creates a ProxyManager with the default options of the cache implementation (without {@code bucket4j.proxy} options).
     * <p>
     * Legacy extension point: implementations overriding only this method don't support ProxyManager options.
     * Override {@link #getProxyManagerBuilder(String)} instead.
     */
    public AbstractProxyManager<T> getProxyManager(String cacheName) {
        var builder = getProxyManagerBuilder(cacheName);
        if (builder == null) {
            throw new UnsupportedOperationException(
                    "%s must override getProxyManagerBuilder(String) or getProxyManager(String)".formatted(getClass().getName()));
        }
        return builder.build();
    }

    protected AbstractProxyManager<T> createProxyManager(String cacheName, ProxyManagerProperties proxyProperties) {
        var builder = getProxyManagerBuilder(cacheName);
        if (builder == null) {
            if (proxyProperties.hasCustomSettings()) {
                throw new ProxyManagerConfigurationException(cacheName,
                        "The cache resolver %s does not support ProxyManager options (bucket4j.proxy) for cache '%s'"
                                .formatted(getClass().getName(), cacheName));
            }
            return getProxyManager(cacheName);
        }
        applyProxyManagerProperties(cacheName, builder, proxyProperties);
        return builder.build();
    }

    static void applyProxyManagerProperties(String cacheName, AbstractProxyManagerBuilder<?, ?, ?> builder, ProxyManagerProperties proxyProperties) {
        var strategy = proxyProperties.getEffectiveExpirationStrategy();
        var duration = proxyProperties.getExpirationDuration();
        switch (strategy) {
            case DEFAULT -> {
                // keeps the expiration which is preconfigured by the cache implementation
            }
            case NONE -> builder.expirationAfterWrite(null);
            case REFILL_UP_TO_MAX -> {
                requireDuration(cacheName, strategy.name(), duration, true);
                setExpiration(cacheName, builder, strategy.name(),
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(duration));
            }
            case FIXED_TTL -> {
                requireDuration(cacheName, strategy.name(), duration, false);
                setExpiration(cacheName, builder, strategy.name(),
                        ExpirationAfterWriteStrategy.fixedTimeToLive(duration));
            }
        }

        var requestTimeout = proxyProperties.getRequestTimeout();
        if (requestTimeout != null) {
            if (requestTimeout.isZero() || requestTimeout.isNegative()) {
                throw new ProxyManagerConfigurationException(cacheName,
                        "The request timeout of cache '%s' must be positive but was %s".formatted(cacheName, requestTimeout));
            }
            builder.requestTimeout(requestTimeout);
        }
    }

    private static void requireDuration(String cacheName, String strategy, Duration duration, boolean zeroAllowed) {
        if (duration == null || duration.isNegative() || (!zeroAllowed && duration.isZero())) {
            throw new ProxyManagerConfigurationException(cacheName,
                    "The expiration strategy %s of cache '%s' requires a %s expiration duration but was %s"
                            .formatted(strategy, cacheName, zeroAllowed ? "non-negative" : "positive", duration));
        }
    }

    private static void setExpiration(String cacheName, AbstractProxyManagerBuilder<?, ?, ?> builder, String strategy, ExpirationAfterWriteStrategy expiration) {
        if (!builder.isExpireAfterWriteSupported()) {
            throw new ProxyManagerConfigurationException(cacheName,
                    "The cache implementation of cache '%s' (%s) does not support the expiration strategy %s"
                            .formatted(cacheName, builder.getClass().getName(), strategy));
        }
        builder.expirationAfterWrite(expiration);
    }

    private record ProxyManagerKey(String cacheName, ProxyManagerProperties properties) {
    }

    private RateLimitResultWrapper getSyncRateLimitWithWait(Integer numTokens, Bucket bucket, Duration maxWaitTime) {
        try {
            var verboseResult = bucket.asBlocking().asVerbose().tryConsume(numTokens, maxWaitTime);
            return new RateLimitResultWrapper(mapToRateLimitResult(verboseResult, numTokens));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.debug("max-wait-time-interrupted");
            return new RateLimitResultWrapper(RateLimitResult.rejectedResult());
        }
    }

    private RateLimitResultWrapper getSyncRateLimit(Integer numTokens, Bucket bucket) {
        log.debug("consume-token {}; available {}", numTokens, bucket.getAvailableTokens());
        var consumptionProbe = bucket.tryConsumeAndReturnRemaining(numTokens);
        var result = mapToRateLimitResult(consumptionProbe);
        return new RateLimitResultWrapper(result);
    }

    private RateLimitResultWrapper getSyncEstimatedRateLimit(Integer numTokens, Bucket bucket) {
        var estimatedConsumptionProbe = bucket.estimateAbilityToConsume(numTokens);
        if (estimatedConsumptionProbe.canBeConsumed()) {
            log.debug("estimation-can-consume no token taken");
            var result = mapToRateLimitResult(estimatedConsumptionProbe);
            return new RateLimitResultWrapper(result);
        } else {
            log.debug("estimation-cannot-consume take tokens");
            var consumptionProbe = bucket.tryConsumeAndReturnRemaining(numTokens);
            var result = mapToRateLimitResult(consumptionProbe);
            return new RateLimitResultWrapper(result);
        }
    }

    private CompletableFuture<RateLimitResult> getAsyncRateLimit(Integer numTokens, AsyncBucketProxy bucket) {
        CompletableFuture<RateLimitResult> result;
        result = bucket.tryConsumeAndReturnRemaining(numTokens)
                .thenApply(consumptionProbe -> {
                    log.debug("consume-token");
                    return mapToRateLimitResult(consumptionProbe);
                });
        return result;
    }

    private CompletableFuture<RateLimitResult> getAsyncEstimatedRateLimit(Integer numTokens, AsyncBucketProxy bucket) {
        CompletableFuture<RateLimitResult> result;
        result = bucket.estimateAbilityToConsume(numTokens)
                .thenCompose(ecp -> {
                    if (ecp.canBeConsumed()) {
                        log.debug("estimation-can-consume no token taken");
                        return CompletableFuture.completedFuture(mapToRateLimitResult(ecp));
                    } else {
                        log.debug("estimation-cannot-consume take tokens");
                        return bucket.tryConsumeAndReturnRemaining(numTokens)
                                .thenApply(this::mapToRateLimitResult);
                    }
                });
        return result;
    }

    private Bucket getSyncBucket(ConsumeRequest request, AbstractProxyManager<T> proxyManager) {
        var definition = request.bucket();
        return proxyManager
                .builder()
                .withImplicitConfigurationReplacement(definition.configVersion(), definition.tokensInheritanceStrategy())
                .build(castStringToCacheKey(request.key()), definition::configuration)
                .toListenable(request.metricBucketListener());
    }

    private AsyncBucketProxy getAsyncBucketProxy(ConsumeRequest request, AbstractProxyManager<T> proxyManager) {
        var definition = request.bucket();
        return proxyManager.asAsync()
                .builder()
                .withImplicitConfigurationReplacement(definition.configVersion(), definition.tokensInheritanceStrategy())
                .build(castStringToCacheKey(request.key()), () -> CompletableFuture.completedFuture(definition.configuration()))
                .toListenable(request.metricBucketListener());
    }

    private RateLimitResult mapToRateLimitResult(EstimationProbe estimatedConsumptionProbe) {
        return RateLimitResult
                .builder()
                .estimation(true)
                .consumed(estimatedConsumptionProbe.canBeConsumed())
                .remainingTokens(estimatedConsumptionProbe.getRemainingTokens())
                .nanosToWaitForReset(0)
                .nanosToWaitForRefill(estimatedConsumptionProbe.getNanosToWaitForRefill())
                .build();
    }

    /**
     * Maps the result of a consumption with max wait time. The state contains the reserved tokens and is
     * calculated before waiting, therefore the available tokens can be negative and the reset time is
     * reduced by the waiting time.
     */
    private RateLimitResult mapToRateLimitResult(VerboseResult<Boolean> verboseResult, long numTokens) {
        var state = verboseResult.getState();
        var operationTimeNanos = verboseResult.getOperationTimeNanos();
        boolean consumed = verboseResult.getValue();
        // time until the reserved (negative) tokens are refilled which is the time the consumption has waited
        long waitedNanos = consumed ? state.calculateDelayNanosAfterWillBePossibleToConsume(0, operationTimeNanos, false) : 0;
        return RateLimitResult
                .builder()
                .estimation(false)
                .consumed(consumed)
                .remainingTokens(Math.max(0, state.getAvailableTokens()))
                .nanosToWaitForReset(Math.max(0, state.calculateFullRefillingTime(operationTimeNanos) - waitedNanos))
                .nanosToWaitForRefill(consumed ? 0 : state.calculateDelayNanosAfterWillBePossibleToConsume(numTokens, operationTimeNanos, false))
                .build();
    }

    private RateLimitResult mapToRateLimitResult(ConsumptionProbe cp) {
        return RateLimitResult
                .builder()
                .estimation(false)
                .consumed(cp.isConsumed())
                .remainingTokens(cp.getRemainingTokens())
                .nanosToWaitForReset(cp.getNanosToWaitForReset())
                .nanosToWaitForRefill(cp.getNanosToWaitForRefill())
                .build();
    }


}
