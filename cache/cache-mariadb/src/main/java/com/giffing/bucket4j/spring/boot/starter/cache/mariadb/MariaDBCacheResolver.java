package com.giffing.bucket4j.spring.boot.starter.cache.mariadb;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import io.github.bucket4j.distributed.jdbc.PrimaryKeyMapper;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.distributed.proxy.ExpiredEntriesCleaner;
import io.github.bucket4j.mysql.Bucket4jMySQL;
import io.github.bucket4j.mysql.MySQLSelectForUpdateBasedProxyManager;
import lombok.RequiredArgsConstructor;

import javax.sql.DataSource;

@RequiredArgsConstructor
public class MariaDBCacheResolver extends AbstractCacheResolverTemplate<String>
        implements SyncCacheResolver, ExpiredEntriesCleaner {

    private final DataSource dataSource;

    private volatile MySQLSelectForUpdateBasedProxyManager<String> cleanupProxyManager;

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

    private Bucket4jMySQL.MySQLSelectForUpdateBasedProxyManagerBuilder<String> createBuilder() {
        return Bucket4jMySQL.selectForUpdateBasedBuilder(dataSource)
                .primaryKeyMapper(PrimaryKeyMapper.STRING);
    }
}
