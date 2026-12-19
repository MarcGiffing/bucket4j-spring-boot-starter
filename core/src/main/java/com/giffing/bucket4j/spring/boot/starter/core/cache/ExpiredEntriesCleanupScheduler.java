package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.properties.ExpiredEntriesCleanupProperties;
import io.github.bucket4j.distributed.proxy.ExpiredEntriesCleaner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;

/**
 * Periodically removes expired buckets for cache implementations which don't remove them automatically
 * (e.g. PostgreSQL). Requires an expiration strategy ({@code bucket4j.proxy.expiration}).
 */
@Slf4j
@RequiredArgsConstructor
public class ExpiredEntriesCleanupScheduler implements InitializingBean, DisposableBean {

    private final ExpiredEntriesCleaner cleaner;

    private final ExpiredEntriesCleanupProperties properties;

    private ThreadPoolTaskScheduler scheduler;

    @Override
    public void afterPropertiesSet() {
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("bucket4j-cleanup-");
        scheduler.initialize();
        scheduler.schedule(this::removeExpiredEntries, new CronTrigger(properties.getCron()));
    }

    /**
     * Removes expired entries in batches until fewer entries than the batch size were removed.
     *
     * @return the total number of removed entries
     */
    public int removeExpiredEntries() {
        int total = 0;
        try {
            int removed;
            do {
                removed = cleaner.removeExpired(properties.getBatchSize());
                total += removed;
            } while (removed >= properties.getBatchSize());
            log.debug("bucket4j-cleanup;removed:{}", total);
        } catch (Exception e) {
            log.error("Failed to remove expired bucket4j entries", e);
        }
        return total;
    }

    @Override
    public void destroy() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }
}
