package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.general.tests.AtomicCacheManagerAssertions;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.JedisPool;

@Testcontainers
class JedisAtomicCacheTest {
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @Test
    void updatesAtomicallyAcrossManagers() throws Exception {
        try (var pool = new JedisPool(redis.getHost(), redis.getFirstMappedPort())) {
            var first = new JedisCacheManager<String, Bucket4JConfiguration>(pool, "atomic", Bucket4JConfiguration.class);
            var second = new JedisCacheManager<String, Bucket4JConfiguration>(pool, "atomic", Bucket4JConfiguration.class);
            AtomicCacheManagerAssertions.verify(first, second);
        }
    }
}
