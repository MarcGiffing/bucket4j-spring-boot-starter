package com.giffing.bucket4j.spring.boot.starter.general.tests.method.async;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = AsyncMethodTestApplication.class,
        properties = {
                "bucket4j.cache-provider=hazelcast-reactive",
                "bucket4j.methods[0].name=future",
                "bucket4j.methods[0].cache-name=buckets",
                "bucket4j.methods[0].dry-run=true",
                "bucket4j.methods[0].rate-limit.cache-key='async-future-dry-run'",
                "bucket4j.methods[0].rate-limit.bandwidths[0].capacity=1",
                "bucket4j.methods[0].rate-limit.bandwidths[0].time=1",
                "bucket4j.methods[0].rate-limit.bandwidths[0].unit=hours"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AsyncMethodDryRunTest {

    @Autowired
    private AsyncMethodService service;

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_allow_limited_async_method_calls_and_log_dry_run(CapturedOutput output) {
        assertThat(service.future("first").join()).isEqualTo("future:first");
        assertThat(service.future("second").join()).isEqualTo("future:second");

        assertThat(output).contains("dry-run; rate limit would reject method; configuration:future");
    }
}
