package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricBucketListener;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.TimeMeter;
import io.github.bucket4j.TokensInheritanceStrategy;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.ClientSideConfig;
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.AbstractCompareAndSwapBasedProxyManager;
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.AsyncCompareAndSwapOperation;
import io.github.bucket4j.distributed.proxy.generic.compare_and_swap.CompareAndSwapOperation;
import io.github.bucket4j.distributed.remote.RemoteBucketState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class MaxWaitTimeCacheResolverTest {

    private static final BucketConfiguration ONE_TOKEN_PER_200_MS = BucketConfiguration.builder()
            .addLimit(Bandwidth.builder().capacity(1).refillIntervally(1, Duration.ofMillis(200)).build())
            .build();

    /**
     * The bucket uses a fixed clock, therefore the waiting time is always 200ms independent of pauses during the test.
     */
    private static final TimeMeter FIXED_CLOCK = new TimeMeter() {
        @Override
        public long currentTimeNanos() {
            return 0;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }
    };

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    @AfterEach
    void tear_down() {
        scheduler.shutdownNow();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void should_wait_for_token_within_max_wait_time(boolean async) {
        var proxy = new InMemoryCacheResolver(async).resolve("cache");

        assertThat(consume(proxy, Duration.ofSeconds(2)).isConsumed()).isTrue();
        long start = System.nanoTime();
        var result = consume(proxy, Duration.ofSeconds(2));

        assertThat(result.isConsumed()).isTrue();
        assertThat(result.getRemainingTokens()).isZero();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(200));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void should_not_count_waiting_time_to_reset_time(boolean async) {
        var proxy = new InMemoryCacheResolver(async).resolve("cache");
        consume(proxy, Duration.ofSeconds(2));

        var result = consume(proxy, Duration.ofSeconds(2));

        assertThat(result.isConsumed()).isTrue();
        assertThat(result.getNanosToWaitForReset()).isEqualTo(Duration.ofMillis(200).toNanos());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void should_reject_immediately_when_max_wait_time_is_too_short(boolean async) {
        var proxy = new InMemoryCacheResolver(async).resolve("cache");

        assertThat(consume(proxy, Duration.ofMillis(10)).isConsumed()).isTrue();
        var result = consume(proxy, Duration.ofMillis(10));

        assertThat(result.isConsumed()).isFalse();
        assertThat(result.getNanosToWaitForRefill()).isEqualTo(Duration.ofMillis(200).toNanos());
    }

    @Test
    void should_not_block_the_caller_in_async_mode() {
        var proxy = new InMemoryCacheResolver(true).resolve("cache");
        consume(proxy, Duration.ofSeconds(2));

        var future = proxy.tryConsumeAndReturnRemaining(request(Duration.ofSeconds(2))).getRateLimitResultCompletableFuture();

        assertThat(future).isNotDone();
        assertThat(future.orTimeout(2, TimeUnit.SECONDS).join().isConsumed()).isTrue();
    }

    @Test
    void should_not_execute_continuation_on_scheduler_thread() throws Exception {
        var schedulerThread = scheduler.submit(Thread::currentThread).get();
        var proxy = new InMemoryCacheResolver(true).resolve("cache");
        consume(proxy, Duration.ofSeconds(2));

        var continuationThread = proxy.tryConsumeAndReturnRemaining(request(Duration.ofSeconds(2)))
                .getRateLimitResultCompletableFuture()
                .thenApply(result -> Thread.currentThread())
                .orTimeout(2, TimeUnit.SECONDS)
                .join();

        assertThat(continuationThread).isNotSameAs(schedulerThread);
    }

    @ParameterizedTest
    @ValueSource(strings = {"consume", "estimation", "max-wait", "failure"})
    void should_not_execute_continuation_on_cache_io_thread(String mode) {
        var release = new CountDownLatch(1);
        var ioThreads = Executors.newSingleThreadExecutor(r -> new Thread(r, "cache-io"));
        try {
            Executor gatedIoExecutor = command -> ioThreads.execute(() -> {
                awaitUninterruptibly(release);
                command.run();
            });
            var proxyManager = new InMemoryProxyManager(gatedIoExecutor);
            proxyManager.failing = mode.equals("failure");
            var proxy = new InMemoryCacheResolver(true, proxyManager).resolve("cache");
            var request = mode.equals("max-wait") ? request(Duration.ofSeconds(2)) : request(null, mode.equals("estimation"));

            var continuationThread = proxy.tryConsumeAndReturnRemaining(request)
                    .getRateLimitResultCompletableFuture()
                    .handle((result, throwable) -> Thread.currentThread().getName());
            release.countDown();

            assertThat(continuationThread.orTimeout(2, TimeUnit.SECONDS).join()).isNotEqualTo("cache-io");
        } finally {
            ioThreads.shutdownNow();
        }
    }

    @Test
    void should_reject_estimation_combined_with_max_wait() {
        var builder = ConsumeRequest.builder()
                .key("key")
                .bucket(new ConsumeRequest.BucketDefinition(ONE_TOKEN_PER_200_MS, 1, TokensInheritanceStrategy.RESET))
                .numTokens(1)
                .estimation(true)
                .maxWait(new ConsumeRequest.MaxWait(Duration.ofSeconds(1), () -> scheduler))
                .metricBucketListener(mock(MetricBucketListener.class));

        assertThatThrownBy(builder::build).isInstanceOf(IllegalArgumentException.class);
    }

    private RateLimitResult consume(ProxyManagerWrapper proxy, Duration maxWaitTime) {
        var wrapper = proxy.tryConsumeAndReturnRemaining(request(maxWaitTime));
        return wrapper.isSynchronous()
                ? wrapper.getRateLimitResult()
                : wrapper.getRateLimitResultCompletableFuture().orTimeout(5, TimeUnit.SECONDS).join();
    }

    private ConsumeRequest request(Duration maxWaitTime) {
        return request(maxWaitTime, false);
    }

    private ConsumeRequest request(Duration maxWaitTime, boolean estimation) {
        return ConsumeRequest.builder()
                .key("key")
                .bucket(new ConsumeRequest.BucketDefinition(ONE_TOKEN_PER_200_MS, 1, TokensInheritanceStrategy.RESET))
                .numTokens(1)
                .estimation(estimation)
                .maxWait(maxWaitTime == null ? null : new ConsumeRequest.MaxWait(maxWaitTime, () -> scheduler))
                .metricBucketListener(mock(MetricBucketListener.class))
                .build();
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static class InMemoryCacheResolver extends AbstractCacheResolverTemplate<String> implements SyncCacheResolver, AsyncCacheResolver {

        private final boolean async;

        private final InMemoryProxyManager proxyManager;

        InMemoryCacheResolver(boolean async) {
            this(async, new InMemoryProxyManager(Runnable::run));
        }

        InMemoryCacheResolver(boolean async, InMemoryProxyManager proxyManager) {
            this.async = async;
            this.proxyManager = proxyManager;
        }

        @Override
        public String castStringToCacheKey(String key) {
            return key;
        }

        @Override
        public boolean isAsync() {
            return async;
        }

        @Override
        public AbstractProxyManager<String> getProxyManager(String cacheName) {
            return proxyManager;
        }
    }

    private static class InMemoryProxyManager extends AbstractCompareAndSwapBasedProxyManager<String> {

        private final Map<String, byte[]> states = new ConcurrentHashMap<>();

        /**
         * Simulates the I/O threads of an asynchronous cache client which complete the futures.
         */
        private final Executor ioExecutor;

        private volatile boolean failing;

        InMemoryProxyManager(Executor ioExecutor) {
            super(ClientSideConfig.getDefault().withClientClock(FIXED_CLOCK));
            this.ioExecutor = ioExecutor;
        }

        @Override
        protected CompareAndSwapOperation beginCompareAndSwapOperation(String key) {
            return new CompareAndSwapOperation() {
                @Override
                public Optional<byte[]> getStateData(Optional<Long> timeoutNanos) {
                    return Optional.ofNullable(states.get(key));
                }

                @Override
                public boolean compareAndSwap(byte[] originalData, byte[] newData, RemoteBucketState newState, Optional<Long> timeoutNanos) {
                    return swap(key, originalData, newData);
                }
            };
        }

        @Override
        protected AsyncCompareAndSwapOperation beginAsyncCompareAndSwapOperation(String key) {
            return new AsyncCompareAndSwapOperation() {
                @Override
                public CompletableFuture<Optional<byte[]>> getStateData(Optional<Long> timeoutNanos) {
                    return CompletableFuture.supplyAsync(() -> {
                        if (failing) {
                            throw new IllegalStateException("cache not available");
                        }
                        return Optional.ofNullable(states.get(key));
                    }, ioExecutor);
                }

                @Override
                public CompletableFuture<Boolean> compareAndSwap(byte[] originalData, byte[] newData, RemoteBucketState newState, Optional<Long> timeoutNanos) {
                    return CompletableFuture.supplyAsync(() -> swap(key, originalData, newData), ioExecutor);
                }
            };
        }

        private boolean swap(String key, byte[] originalData, byte[] newData) {
            if (originalData == null) {
                return states.putIfAbsent(key, newData) == null;
            }
            var swapped = new boolean[1];
            states.computeIfPresent(key, (k, current) -> {
                swapped[0] = Arrays.equals(current, originalData);
                return swapped[0] ? newData : current;
            });
            return swapped[0];
        }

        @Override
        public void removeProxy(String key) {
            states.remove(key);
        }

        @Override
        protected CompletableFuture<Void> removeAsync(String key) {
            states.remove(key);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public boolean isAsyncModeSupported() {
            return true;
        }
    }
}
