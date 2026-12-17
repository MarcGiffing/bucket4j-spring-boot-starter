package com.giffing.bucket4j.spring.boot.starter.general.tests.method.method;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
        "bucket4j.methods[0].name=post-override",
        "bucket4j.methods[0].cache-name=buckets",
        "bucket4j.methods[0].rate-limit.cache-key='base'",
        "bucket4j.methods[0].rate-limit.execute-condition=false",
        "bucket4j.methods[0].rate-limit.skip-condition=true",
        "bucket4j.methods[0].rate-limit.post-execute-condition=#root == 'consume' and #user != null",
        "bucket4j.methods[0].rate-limit.num-tokens=2",
        "bucket4j.methods[0].rate-limit.bandwidths[0].capacity=2",
        "bucket4j.methods[0].rate-limit.bandwidths[0].time=1",
        "bucket4j.methods[0].rate-limit.bandwidths[0].unit=hours"
})
@DirtiesContext
public class MethodPostOverrideTest {

    @Autowired
    private TestService service;

    @Test
    void postCheckUsesAnnotationOverridesAndMethodArguments() {
        assertEquals("free", service.withPostOverride("alice", "free"));
        assertEquals("consume", service.withPostOverride("alice", "consume"));
        assertThrows(RateLimitException.class, () -> service.withPostOverride("alice", "consume"));
        assertEquals("consume", service.withPostOverride("bob", "consume"));
        assertThrows(RateLimitException.class, () -> service.withPostOverride("bob", "consume"));
        assertDoesNotThrow(() -> {
            service.withPostOverride("ignored", "consume");
            service.withPostOverride("ignored", "consume");
            service.withPostOverride("blocked", "consume");
            service.withPostOverride("blocked", "consume");
        });
    }
}
