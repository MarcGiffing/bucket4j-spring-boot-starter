package com.giffing.bucket4j.spring.boot.starter.cache.postgresql;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnBucket4jEnabled;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnCache;
import com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional.ConditionalOnSynchronousPropertyCondition;
import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ExpiredEntriesCleanupScheduler;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import io.github.bucket4j.distributed.proxy.ExpiredEntriesCleaner;
import io.github.bucket4j.postgresql.Bucket4jPostgreSQL;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureOrder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.log.LogAccessor;

import javax.sql.DataSource;

@AutoConfiguration
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnBucket4jEnabled
@ConditionalOnSynchronousPropertyCondition
@ConditionalOnClass(Bucket4jPostgreSQL.class)
@ConditionalOnCache("postgresql")
@EnableConfigurationProperties({Bucket4JBootProperties.class})
public class PostgreSQLBucket4jConfiguration {

    private static final LogAccessor log = new LogAccessor(PostgreSQLBucket4jConfiguration.class);

    private final DataSource dataSource;

    public PostgreSQLBucket4jConfiguration(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Bean
    @ConditionalOnMissingBean(SyncCacheResolver.class)
    public SyncCacheResolver bucket4jCacheResolver() {
        return new PostgreSQLCacheResolver(dataSource);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = Bucket4JBootProperties.PROPERTY_PREFIX + ".expired-entries-cleanup", name = "enabled", havingValue = "true")
    public ExpiredEntriesCleanupScheduler bucket4jExpiredEntriesCleanupScheduler(SyncCacheResolver cacheResolver, Bucket4JBootProperties properties) {
        if (!(cacheResolver instanceof ExpiredEntriesCleaner cleaner)) {
            throw new IllegalStateException("The cache resolver %s does not support the removal of expired entries"
                    .formatted(cacheResolver.getClass().getName()));
        }
        var strategy = properties.getProxy().getEffectiveExpirationStrategy();
        if (strategy == ExpirationStrategy.DEFAULT || strategy == ExpirationStrategy.NONE) {
            log.warn("bucket4j.expired-entries-cleanup is enabled but no global expiration strategy is configured (bucket4j.proxy.expiration.strategy). Only buckets with an expiration on filter or method level are removed.");
        }
        return new ExpiredEntriesCleanupScheduler(cleaner, properties.getExpiredEntriesCleanup());
    }

}



