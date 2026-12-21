package com.giffing.bucket4j.spring.boot.starter.general.tests.method.method;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = MethodTestApplication.class, properties = {
        "bucket4j.methods[0].name=default",
        "bucket4j.methods[0].cache-name=buckets",
        "bucket4j.methods[0].dry-run=true",
        "bucket4j.methods[0].rate-limit.cache-key='dry-run'",
        "bucket4j.methods[0].rate-limit.bandwidths[0].capacity=1",
        "bucket4j.methods[0].rate-limit.bandwidths[0].time=1",
        "bucket4j.methods[0].rate-limit.bandwidths[0].unit=hours"
})
@DirtiesContext
class MethodDryRunTest {

    @Autowired
    private TestService testService;

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_allow_limited_method_calls_and_log_dry_run(CapturedOutput output) {
        assertThat(testService.withFallbackMethod("first")).isEqualTo("normal-method-executed;param:first");
        assertThat(testService.withFallbackMethod("second")).isEqualTo("normal-method-executed;param:second");

        assertThat(output).contains("dry-run; rate limit would reject method; configuration:default");
    }
}
