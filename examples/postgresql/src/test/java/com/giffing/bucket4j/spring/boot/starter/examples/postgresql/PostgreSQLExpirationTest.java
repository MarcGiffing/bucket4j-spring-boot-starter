package com.giffing.bucket4j.spring.boot.starter.examples.postgresql;

import com.giffing.bucket4j.spring.boot.starter.core.cache.ExpiredEntriesCleanupScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "bucket4j.proxy.expiration.strategy=fixed-ttl",
        "bucket4j.proxy.expiration.duration=1s",
        "bucket4j.expired-entries-cleanup.enabled=true",
        "bucket4j.expired-entries-cleanup.batch-size=1",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].id=expiration",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=5",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=10",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=seconds",
        "bucket4j.filters[0].url=^(/hello).*",
})
@AutoConfigureMockMvc
@DirtiesContext
class PostgreSQLExpirationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ExpiredEntriesCleanupScheduler cleanupScheduler;

    @Test
    void should_remove_expired_buckets_with_cleanup() throws Exception {
        mockMvc.perform(get("/hello")).andExpect(status().isOk());
        assertThat(countBucketsWithExpiration()).isPositive();

        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(200))
                .until(() -> cleanupScheduler.removeExpiredEntries() > 0);

        assertThat(countBucketsWithExpiration()).isZero();
    }

    private Integer countBucketsWithExpiration() {
        return jdbcTemplate.queryForObject("select count(*) from bucket where expires_at is not null", Integer.class);
    }

}
