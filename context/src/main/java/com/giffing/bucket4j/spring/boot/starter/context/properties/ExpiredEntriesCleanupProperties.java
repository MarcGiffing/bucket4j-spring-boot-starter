package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.scheduling.support.CronExpression;

/**
 * Periodically removes expired buckets from caches which don't remove them automatically
 * (currently only PostgreSQL). Requires a configured expiration strategy.
 */
@Data
public class ExpiredEntriesCleanupProperties {

    /**
     * Enables the periodic removal of expired buckets.
     */
    private boolean enabled = false;

    /**
     * Cron expression which defines when the cleanup is executed. Defaults to every hour.
     */
    @NotBlank
    private String cron = "0 0 * * * *";

    /**
     * The maximum number of buckets which are removed in one transaction.
     */
    @Min(1)
    private int batchSize = 1000;

    @AssertTrue(message = "Invalid cron expression for the expired entries cleanup.")
    @JsonIgnore
    public boolean isCronValid() {
        return cron == null || CronExpression.isValidExpression(cron);
    }

}
