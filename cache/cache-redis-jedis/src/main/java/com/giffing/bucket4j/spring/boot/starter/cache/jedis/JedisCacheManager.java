package com.giffing.bucket4j.spring.boot.starter.cache.jedis;


import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheUpdateEvent;
import lombok.extern.slf4j.Slf4j;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

@Slf4j
public class JedisCacheManager<K, V> implements CacheManager<K, V> {

    private static final String UPDATE_IF_UNCHANGED = """
            local current = redis.call('HGET', KEYS[1], ARGV[1])
            if (ARGV[2] == '0' and current) or (ARGV[2] == '1' and current ~= ARGV[3]) then
                return 0
            end
            redis.call('HSET', KEYS[1], ARGV[1], ARGV[4])
            if current then redis.call('PUBLISH', ARGV[5], ARGV[6]) end
            return 1
            """;
    private final JedisPool pool;
    private final String cacheName;
    private final Class<V> valueType;
    private final ObjectMapper objectMapper;
    private final String updateChannel;

    /**
     * @param pool      The JedisPool to use for reading/writing data to the cache
     * @param cacheName The name of the cache.
     * @param valueType The type of the data. This is required for parsing and should always match the V of this class.
     */
    public JedisCacheManager(JedisPool pool, String cacheName, Class<V> valueType) {
        this.pool = pool;
        this.cacheName = cacheName;
        this.valueType = valueType;

        this.objectMapper = new ObjectMapper();
        this.updateChannel = cacheName.concat(":update");
    }


    @Override
    public V getValue(K key) {
        try (Jedis jedis = pool.getResource()) {
            String serializedValue = jedis.hget(cacheName, objectMapper.writeValueAsString(key));
            return serializedValue != null ? objectMapper.readValue(serializedValue, this.valueType) : null;
        } catch (JacksonException e) {
            log.warn("Exception occurred while retrieving key '{}' from cache '{}'. Message: {}", key, cacheName, e.getMessage());
            return null;
        }
    }

    @Override
    public void setValue(K key, V value) {
        try (Jedis jedis = pool.getResource()) {
            V oldValue = getValue(key);

            String serializedKey = objectMapper.writeValueAsString(key);
            String serializedValue = objectMapper.writeValueAsString(value);
            jedis.hset(this.cacheName, serializedKey, serializedValue);

            //publish an update event if the key already existed
            if (oldValue != null) {
                CacheUpdateEvent<K, V> updateEvent = new CacheUpdateEvent<>(key, oldValue, value);
                jedis.publish(this.updateChannel, objectMapper.writeValueAsString(updateEvent));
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
        try (Jedis jedis = pool.getResource()) {
        while (true) {
            String raw = jedis.hget(cacheName, serializedKey);
            V current = raw == null ? null : objectMapper.readValue(raw, valueType);
            if (!shouldUpdate.test(current)) {
                return current;
            }
            String event = current == null ? "" : objectMapper.writeValueAsString(new CacheUpdateEvent<>(key, current, newValue));
            Object result = jedis.eval(UPDATE_IF_UNCHANGED, List.of(cacheName),
                    List.of(serializedKey, raw == null ? "0" : "1", raw == null ? "" : raw,
                            serializedValue, updateChannel, event));
            if (Long.valueOf(1).equals(result)) {
                return newValue;
            }
            if (!Long.valueOf(0).equals(result)) {
                throw new IllegalStateException("Unexpected Redis update result: " + result);
            }
        }
        }
    }
}
