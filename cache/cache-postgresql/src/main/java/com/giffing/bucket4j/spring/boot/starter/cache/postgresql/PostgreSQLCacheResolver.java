package com.giffing.bucket4j.spring.boot.starter.cache.postgresql;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import io.github.bucket4j.distributed.jdbc.PrimaryKeyMapper;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.distributed.proxy.ExpiredEntriesCleaner;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.postgresql.Bucket4jPostgreSQL;
import io.github.bucket4j.postgresql.PostgreSQLSelectForUpdateBasedProxyManager;

import javax.sql.DataSource;

/**
 * This class is the PostgreSQL (JDBC) implementation of the {@link CacheResolver}.
 * It uses Bucket4Js {@link PostgreSQLSelectForUpdateBasedProxyManager} to implement the {@link ProxyManager}.
 * <p>
 * Expired buckets are not removed automatically. They can be removed via {@link #removeExpired(int)}.
 */
public class PostgreSQLCacheResolver extends AbstractCacheResolverTemplate<String> implements SyncCacheResolver, ExpiredEntriesCleaner {

    private final DataSource dataSource;

    private volatile PostgreSQLSelectForUpdateBasedProxyManager<String> cleanupProxyManager;

    public PostgreSQLCacheResolver(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public String castStringToCacheKey(String key) {
        return key;
    }

    @Override
    public boolean isAsync() {
        return false;
    }

    @Override
    protected AbstractProxyManagerBuilder<String, ? extends AbstractProxyManager<String>, ?> getProxyManagerBuilder(String cacheName) {
        return createBuilder();
    }

    @Override
    public int removeExpired(int batchSize) {
        if (cleanupProxyManager == null) {
            synchronized (this) {
                if (cleanupProxyManager == null) {
                    cleanupProxyManager = createBuilder().build();
                }
            }
        }
        return cleanupProxyManager.removeExpired(batchSize);
    }

    private Bucket4jPostgreSQL.PostgreSQLSelectForUpdateBasedProxyManagerBuilder<String> createBuilder() {
        return Bucket4jPostgreSQL.selectForUpdateBasedBuilder(dataSource)
                .primaryKeyMapper(PrimaryKeyMapper.STRING);
    }
}

