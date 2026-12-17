package com.giffing.bucket4j.spring.boot.starter.cache.letucce;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.general.tests.AtomicCacheManagerAssertions;
import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class LettuceAtomicCacheTest {
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @Test
    void updatesAtomicallyAcrossManagers() throws Exception {
        var client = RedisClient.create("redis://" + redis.getHost() + ":" + redis.getFirstMappedPort());
        try {
            var first = new LettuceCacheManager<String, Bucket4JConfiguration>(client, "atomic", Bucket4JConfiguration.class);
            var second = new LettuceCacheManager<String, Bucket4JConfiguration>(client, "atomic", Bucket4JConfiguration.class);
            AtomicCacheManagerAssertions.verify(first, second);
        } finally {
            client.shutdown();
        }
    }
}
