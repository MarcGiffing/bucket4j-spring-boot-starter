package com.giffing.bucket4j.spring.boot.starter.cache.letucce;


import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import io.lettuce.core.RedisClient;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.api.sync.RedisCommands;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;
import java.util.function.Predicate;

@Slf4j
public class LettuceCacheManager<K, V> implements CacheManager<K, V> {
    private static final String UPDATE_IF_UNCHANGED = """
            local current = redis.call('HGET', KEYS[1], ARGV[1])
            if (ARGV[2] == '0' and current) or (ARGV[2] == '1' and current ~= ARGV[3]) then
                return 0
            end
            redis.call('HSET', KEYS[1], ARGV[1], ARGV[4])
            if current then redis.call('PUBLISH', ARGV[5], ARGV[6]) end
            return 1
            """;
    private final RedisCommands<String, String> syncCommands;
    private final String cacheName;
    private final Class<V> valueType;
    private final ObjectMapper objectMapper;
    private final String cacheUpdateChannel;

    /**
     * @param redisClient The RedisClient to use for reading/writing data to the cache
     * @param cacheName   The name of the cache.
     * @param valueType   The type of the data. This is required for parsing and should always match the V of this class.
     */
    protected LettuceCacheManager(RedisClient redisClient, String cacheName, Class<V> valueType) {
        this.syncCommands = redisClient.connect().sync();
        this.cacheName = cacheName;
        this.valueType = valueType;
        this.objectMapper = new ObjectMapper();
        this.cacheUpdateChannel = cacheName.concat(":update");
    }

    @Override
    public V getValue(K key) {
        try {
            String serializedValue = syncCommands.hget(cacheName, objectMapper.writeValueAsString(key));
            return serializedValue != null ? objectMapper.readValue(serializedValue, this.valueType) : null;
        } catch (JacksonException e) {
            log.warn("Exception occurred while retrieving key '{}' from cache '{}'. Message: {}", key, cacheName, e.getMessage());
            return null;
        }
    }

    @Override
    public void setValue(K key, V value) {
        try {
            V oldValue = getValue(key);

            String serializedKey = objectMapper.writeValueAsString(key);
            String serializedValue = objectMapper.writeValueAsString(value);
            syncCommands.hset(this.cacheName, serializedKey, serializedValue);

            //if the key did not exist yet, publish an update event
            if (oldValue != null) {
                CacheUpdateEvent<K, V> updateEvent = new CacheUpdateEvent<>(key, oldValue, value);
                syncCommands.publish(cacheUpdateChannel, objectMapper.writeValueAsString(updateEvent));
            }
        } catch (JacksonException e) {
            log.warn("Exception occurred while setting key '{}' in cache '{}'. Message: {}", key, cacheName, e.getMessage());
            throw new IllegalStateException(e);
        }
    }

    @Override
    public V updateIf(K key, V newValue, Predicate<V> shouldUpdate) {
        Objects.requireNonNull(newValue, "newValue");
        Objects.requireNonNull(shouldUpdate, "shouldUpdate");
        String serializedKey = objectMapper.writeValueAsString(key);
        String serializedValue = objectMapper.writeValueAsString(newValue);
        while (true) {
            String raw = syncCommands.hget(cacheName, serializedKey);
            V current = raw == null ? null : objectMapper.readValue(raw, valueType);
            if (!shouldUpdate.test(current)) {
                return current;
            }
            String event = current == null ? "" : objectMapper.writeValueAsString(new CacheUpdateEvent<>(key, current, newValue));
            Long result = syncCommands.eval(UPDATE_IF_UNCHANGED, ScriptOutputType.INTEGER, new String[]{cacheName},
                    serializedKey, raw == null ? "0" : "1", raw == null ? "" : raw,
                    serializedValue, cacheUpdateChannel, event);
            if (Long.valueOf(1).equals(result)) {
                return newValue;
            }
            if (!Long.valueOf(0).equals(result)) {
                throw new IllegalStateException("Unexpected Redis update result: " + result);
            }
        }
    }
}
