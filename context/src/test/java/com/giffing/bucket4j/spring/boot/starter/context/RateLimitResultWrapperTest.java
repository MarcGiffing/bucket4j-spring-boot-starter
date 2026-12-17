package com.giffing.bucket4j.spring.boot.starter.context;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitResultWrapperTest {

    @Test
    void should_expose_either_synchronous_or_asynchronous_result() {
        var result = RateLimitResult.builder().consumed(false).build();
        var future = CompletableFuture.completedFuture(result);
        var sync = new RateLimitResultWrapper(result);
        var async = new RateLimitResultWrapper(future);

        assertThat(sync.isSynchronous()).isTrue();
        assertThat(async.isSynchronous()).isFalse();
        assertThat(sync.getRateLimitResult()).isSameAs(result);
        assertThat(async.getRateLimitResultCompletableFuture()).isSameAs(future);
        assertThatThrownBy(sync::getRateLimitResultCompletableFuture)
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("asynchronous").hasMessageContaining("synchronous");
        assertThatThrownBy(async::getRateLimitResult)
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("synchronous").hasMessageContaining("asynchronous");
    }

    @Test
    void should_reject_null_results() {
        assertThatThrownBy(() -> new RateLimitResultWrapper((RateLimitResult) null))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("rateLimitResult");
        assertThatThrownBy(() -> new RateLimitResultWrapper((CompletableFuture<RateLimitResult>) null))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("rateLimitResultCompletableFuture");
    }
}
