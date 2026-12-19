package com.giffing.bucket4j.spring.boot.starter.cache.redisson;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheResolver;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.redis.redisson.Bucket4jRedisson;
import org.redisson.command.CommandAsyncExecutor;

import java.time.Duration;

/**
 * This class is the Redis implementation of the {@link CacheResolver}.
 */
public class RedissonCacheResolver extends AbstractCacheResolverTemplate<String> implements AsyncCacheResolver {

    private final CommandAsyncExecutor commandExecutor;

    public RedissonCacheResolver(CommandAsyncExecutor commandExecutor) {
        this.commandExecutor = commandExecutor;
    }

    @Override
    public String castStringToCacheKey(String key) {
        return key;
    }

    @Override
    public boolean isAsync() {
        return true;
    }

    @Override
    protected AbstractProxyManagerBuilder<String, ? extends AbstractProxyManager<String>, ?> getProxyManagerBuilder(String cacheName) {
        return Bucket4jRedisson.casBasedBuilder(commandExecutor)
                .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)));
    }
}
