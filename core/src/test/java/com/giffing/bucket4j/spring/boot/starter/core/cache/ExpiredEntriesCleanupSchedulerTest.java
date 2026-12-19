package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.properties.ExpiredEntriesCleanupProperties;
import io.github.bucket4j.distributed.proxy.ExpiredEntriesCleaner;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ExpiredEntriesCleanupSchedulerTest {

    @Test
    void should_remove_entries_in_batches_until_batch_is_not_full() {
        var cleaner = mock(ExpiredEntriesCleaner.class);
        when(cleaner.removeExpired(10)).thenReturn(10, 10, 3);

        var removed = new ExpiredEntriesCleanupScheduler(cleaner, properties(10)).removeExpiredEntries();

        assertThat(removed).isEqualTo(23);
        verify(cleaner, times(3)).removeExpired(10);
    }

    @Test
    void should_not_propagate_cleanup_errors() {
        var cleaner = mock(ExpiredEntriesCleaner.class);
        when(cleaner.removeExpired(anyInt())).thenThrow(new IllegalStateException("db down"));

        var removed = new ExpiredEntriesCleanupScheduler(cleaner, properties(10)).removeExpiredEntries();

        assertThat(removed).isZero();
    }

    private static ExpiredEntriesCleanupProperties properties(int batchSize) {
        var properties = new ExpiredEntriesCleanupProperties();
        properties.setBatchSize(batchSize);
        return properties;
    }
}
