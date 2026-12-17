package com.giffing.bucket4j.spring.boot.starter.cache.redisson;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.general.tests.AtomicCacheManagerAssertions;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.config.Config;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class RedissonAtomicCacheTest {
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @Test
    void updatesAtomicallyAcrossManagers() throws Exception {
        var config = new Config();
        config.useSingleServer().setAddress("redis://" + redis.getHost() + ":" + redis.getFirstMappedPort());
        var client = Redisson.create(config);
        try {
            var first = new RedissonCacheManager<String, Bucket4JConfiguration>(client, "atomic");
            var second = new RedissonCacheManager<String, Bucket4JConfiguration>(client, "atomic");
            AtomicCacheManagerAssertions.verify(first, second);
        } finally {
            client.shutdown();
        }
    }
}
