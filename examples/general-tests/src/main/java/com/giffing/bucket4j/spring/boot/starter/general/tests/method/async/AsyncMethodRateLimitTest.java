package com.giffing.bucket4j.spring.boot.starter.general.tests.method.async;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        classes = AsyncMethodTestApplication.class,
        properties = {
                "bucket4j.cache-provider=hazelcast-reactive",
                "bucket4j.methods[0].name=future",
                "bucket4j.methods[0].cache-name=buckets",
                "bucket4j.methods[0].rate-limit.cache-key='async-future'",
                "bucket4j.methods[0].rate-limit.bandwidths[0].capacity=1",
                "bucket4j.methods[0].rate-limit.bandwidths[0].time=1",
                "bucket4j.methods[0].rate-limit.bandwidths[0].unit=hours",
                "bucket4j.methods[1].name=mono",
                "bucket4j.methods[1].cache-name=buckets",
                "bucket4j.methods[1].rate-limit.cache-key='async-mono'",
                "bucket4j.methods[1].rate-limit.bandwidths[0].capacity=1",
                "bucket4j.methods[1].rate-limit.bandwidths[0].time=1",
                "bucket4j.methods[1].rate-limit.bandwidths[0].unit=hours",
                "bucket4j.methods[2].name=future-rejected",
                "bucket4j.methods[2].cache-name=buckets",
                "bucket4j.methods[2].rate-limit.cache-key='async-future-rejected'",
                "bucket4j.methods[2].rate-limit.bandwidths[0].capacity=1",
                "bucket4j.methods[2].rate-limit.bandwidths[0].time=1",
                "bucket4j.methods[2].rate-limit.bandwidths[0].unit=hours",
                "bucket4j.methods[3].name=flux-post",
                "bucket4j.methods[3].cache-name=buckets",
                "bucket4j.methods[3].rate-limit.cache-key='async-flux-post'",
                "bucket4j.methods[3].rate-limit.post-execute-condition=#root == 'consume'",
                "bucket4j.methods[3].rate-limit.bandwidths[0].capacity=2",
                "bucket4j.methods[3].rate-limit.bandwidths[0].time=1",
                "bucket4j.methods[3].rate-limit.bandwidths[0].unit=hours"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class AsyncMethodRateLimitTest {

    @Autowired
    private AsyncMethodService service;

    @Test
    void should_apply_rate_limit_and_completion_stage_fallback() {
        assertEquals("future:first", service.future("first").join());
        assertEquals("future-fallback:second", service.future("second").join());
        assertEquals(1, service.getFutureInvocations());
    }

    @Test
    void should_propagate_rate_limit_failure_through_completion_stage() {
        assertEquals("future-rejected:first", service.futureRejected("first").join());

        CompletionException error = assertThrows(CompletionException.class,
                () -> service.futureRejected("second").join());
        assertInstanceOf(RateLimitException.class, error.getCause());
        assertEquals(1, service.getRejectedFutureInvocations());
    }

    @Test
    void should_defer_mono_invocation_and_use_reactive_fallback() {
        Mono<String> first = service.mono("first");
        assertEquals(0, service.getMonoInvocations());
        assertEquals("mono:first", first.block());
        assertEquals(1, service.getMonoInvocations());

        assertEquals("mono-fallback:second", service.mono("second").block());
        assertEquals(1, service.getMonoInvocations());
    }

    @Test
    void should_run_flux_post_check_once_for_the_first_matching_item_per_call() {
        List<String> expected = List.of("skip", "consume", "consume");

        assertEquals(expected, service.fluxPost().collectList().block());
        assertEquals(expected, service.fluxPost().collectList().block());
        assertThrows(RateLimitException.class, () -> service.fluxPost().collectList().block());
        assertEquals(2, service.getFluxInvocations());
    }
}
