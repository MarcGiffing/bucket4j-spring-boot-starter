package com.giffing.bucket4j.spring.boot.starter.cache.jedis;

import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import redis.clients.jedis.JedisPubSub;
import redis.clients.jedis.RedisClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * This class is intended to be used as bean.
 * <p>
 * It will listen to Jedis events on the {cacheName}:update channel, parse them to  {@code CacheUpdateEvent<K, V>}
 * and publish these to the Spring ApplicationEventPublisher
 *
 * @param <K> Type of the cache key
 * @param <V> Type of the cache value
 */
@Slf4j
public class JedisCacheListener<K, V> extends JedisPubSub {

    private final RedisClient redisClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String updateChannel;
    private final JavaType deserializeType;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * @param redisClient The client to use for listening to events
     * @param cacheName The name of the cache. This is used as prefix for the event channels
     * @param keyType   The type of the key. This is required for parsing events and should match the K of this class.
     * @param valueType The type of the value. This is required for parsing events and should match the V of this class.
     */
    public JedisCacheListener(RedisClient redisClient, String cacheName, Class<K> keyType, Class<V> valueType, ApplicationEventPublisher eventPublisher) {
        this.redisClient = redisClient;
        this.updateChannel = cacheName.concat(":update");
        this.deserializeType = objectMapper.getTypeFactory().constructParametricType(CacheUpdateEvent.class, keyType, valueType);
        this.eventPublisher = eventPublisher;
        subscribe();
    }

    public void subscribe() {
        Thread thread = new Thread(() -> {
            AtomicInteger reconnectBackoffTimeMillis = new AtomicInteger(1000);
            // Use a daemon thread so it cannot prevent the JVM from shutting down.
            ScheduledExecutorService executorService = Executors.newSingleThreadScheduledExecutor(task -> {
                Thread resetThread = new Thread(task, "reset-reconnect-backoff-thread");
                resetThread.setDaemon(true);
                return resetThread;
            });
            ScheduledFuture<?> resetTask = null;

            try {
                while (!Thread.currentThread().isInterrupted() && !this.redisClient.getPool().isClosed()) {
                    try {
                        // Reset the backoff after 10 seconds in a separate thread because subscribe blocks.
                        resetTask = executorService.schedule(() -> reconnectBackoffTimeMillis.set(1000), 10000, TimeUnit.MILLISECONDS);

                        redisClient.subscribe(this, updateChannel);
                    } catch (Exception e) {
                        if (this.redisClient.getPool().isClosed()) {
                            break;
                        }
                        log.warn("Failed to connect the Jedis subscriber, attempting to reconnect in {} seconds. " +
                                "Exception was: {}", (reconnectBackoffTimeMillis.get() / 1000), e.getMessage());

                        if (resetTask != null) {
                            resetTask.cancel(true);
                            resetTask = null;
                        }

                        try {
                            Thread.sleep(reconnectBackoffTimeMillis.get());
                            // Exponentially increase the backoff up to 30 seconds.
                            reconnectBackoffTimeMillis.set(Math.min((reconnectBackoffTimeMillis.get() * 2), 30000));
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            log.warn("Jedis subscriber reconnect interrupted; stopping listener.", interrupted);
                        }
                    }
                }
            } finally {
                executorService.shutdownNow();
            }
        }, "JedisSubscriberThread");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void onMessage(String channel, String message) {
        if (channel.equals(updateChannel)) {
            onCacheUpdateEvent(message);
        } else {
            log.debug("Unsupported cache event received of type ");
        }
    }

    private void onCacheUpdateEvent(String message) {
        try {
            CacheUpdateEvent<K, V> event = objectMapper.readValue(message, deserializeType);
            this.eventPublisher.publishEvent(event);
        } catch (JacksonException e) {
            throw new RuntimeException(e);
        }
    }
}
