package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import com.giffing.bucket4j.spring.boot.starter.general.tests.AtomicCacheManagerAssertions;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.RedisClient;

import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers
class JedisAtomicCacheTest {
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @Test
    void should_update_atomically_across_managers() throws Exception {
        try (var client = RedisClient.create(redis.getHost(), redis.getFirstMappedPort())) {
            var first = new JedisCacheManager<String, Bucket4JConfiguration>(client, "atomic", Bucket4JConfiguration.class);
            var second = new JedisCacheManager<String, Bucket4JConfiguration>(client, "atomic", Bucket4JConfiguration.class);
            AtomicCacheManagerAssertions.verify(first, second);
        }
    }

    @Test
    void should_publish_configuration_updates_via_redis_client() throws Exception {
        var client = RedisClient.create(redis.getHost(), redis.getFirstMappedPort());
        var events = new LinkedBlockingQueue<Object>();
        var listener = new JedisCacheListener<>(client, "notifications", String.class,
                Bucket4JConfiguration.class, events::add);
        try {
            await().atMost(Duration.ofSeconds(10)).until(listener::isSubscribed);
            var manager = new JedisCacheManager<String, Bucket4JConfiguration>(
                    client, "notifications", Bucket4JConfiguration.class);
            var first = new Bucket4JConfiguration();
            first.setId("filter");
            manager.setValue("filter", first);
            assertThat(events.poll(200, TimeUnit.MILLISECONDS)).isNull();

            var second = new Bucket4JConfiguration();
            second.setId("filter");
            second.setMinorVersion(2);
            manager.setValue("filter", second);
            var event = events.poll(10, TimeUnit.SECONDS);
            assertThat(event).isInstanceOf(CacheUpdateEvent.class);
            var update = (CacheUpdateEvent<?, ?>) event;
            assertThat(update.getKey()).isEqualTo("filter");
            assertThat(update.getOldValue()).isEqualTo(first);
            assertThat(update.getNewValue()).isEqualTo(second);

            var third = new Bucket4JConfiguration();
            third.setId("filter");
            third.setMinorVersion(3);
            assertThat(manager.updateIf("filter", third, current -> true)).isEqualTo(third);
            var atomicEvent = events.poll(10, TimeUnit.SECONDS);
            assertThat(atomicEvent).isInstanceOf(CacheUpdateEvent.class);
            var atomicUpdate = (CacheUpdateEvent<?, ?>) atomicEvent;
            assertThat(atomicUpdate.getKey()).isEqualTo("filter");
            assertThat(atomicUpdate.getOldValue()).isEqualTo(second);
            assertThat(atomicUpdate.getNewValue()).isEqualTo(third);
        } finally {
            client.close();
            if (listener.isSubscribed()) {
                listener.unsubscribe();
            }
        }
    }
}
