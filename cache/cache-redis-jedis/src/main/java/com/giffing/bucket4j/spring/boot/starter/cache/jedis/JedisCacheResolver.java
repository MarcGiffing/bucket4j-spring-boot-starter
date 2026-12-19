package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.core.cache.AbstractCacheResolverTemplate;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AbstractProxyManager;
import io.github.bucket4j.distributed.proxy.AbstractProxyManagerBuilder;
import io.github.bucket4j.redis.jedis.Bucket4jJedis;
import redis.clients.jedis.RedisClient;

import java.time.Duration;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * This class is the Redis implementation of the {@link CacheResolver}.
 *
 */
public class JedisCacheResolver extends AbstractCacheResolverTemplate<byte[]> implements SyncCacheResolver {

    private final RedisClient client;

    public JedisCacheResolver(RedisClient client) {
        this.client = client;
    }

    @Override
    public boolean isAsync() {
        return false;
    }

    @Override
    public byte[] castStringToCacheKey(String key) {
        return key.getBytes(UTF_8);
    }

    @Override
    protected AbstractProxyManagerBuilder<byte[], ? extends AbstractProxyManager<byte[]>, ?> getProxyManagerBuilder(String cacheName) {
        return Bucket4jJedis.casBasedBuilder(client)
                .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)));
    }
}
