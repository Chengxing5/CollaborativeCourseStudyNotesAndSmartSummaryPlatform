package com.example.notes.common;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Redis 的统一封装：缓存、黑名单、计数器、Stream、频道。 */
@Service
@RequiredArgsConstructor
public class RedisService {

    private final StringRedisTemplate redis;

    // ---------- 基础 ----------

    public void set(String key, String value, Duration ttl) {
        redis.opsForValue().set(key, value, ttl);
    }

    public String get(String key) {
        return redis.opsForValue().get(key);
    }

    public void delete(String key) {
        redis.delete(key);
    }

    public boolean exists(String key) {
        return Boolean.TRUE.equals(redis.hasKey(key));
    }

    /** 自增并设置过期时间（首次设置），用于配额与限流计数。 */
    public long increment(String key, Duration ttl) {
        Long value = redis.opsForValue().increment(key);
        if (value != null && value == 1L) {
            redis.expire(key, ttl);
        }
        return value == null ? 0 : value;
    }

    public long getCounter(String key) {
        String value = redis.opsForValue().get(key);
        return value == null ? 0 : Long.parseLong(value);
    }

    // ---------- JWT 黑名单 ----------

    public void blacklist(String jti, Duration ttl) {
        set("jwt:blacklist:" + jti, "1", ttl);
    }

    public boolean isBlacklisted(String jti) {
        return exists("jwt:blacklist:" + jti);
    }

    // ---------- 令牌桶限流 ----------

    public boolean tryConsume(String bucket, int limit, Duration window) {
        return increment("rate:" + bucket, window) <= limit;
    }

    // ---------- Stream ----------

    public void createGroupIfAbsent(String stream, String group) {
        try {
            redis.execute((org.springframework.data.redis.core.RedisCallback<Object>) connection ->
                    connection.streamCommands().xGroupCreate(
                            redis.getStringSerializer().serialize(stream),
                            group,
                            ReadOffset.from("0"),
                            true));
        } catch (Exception ignored) {
            // BUSYGROUP: 已存在
        }
    }

    public RecordId addToStream(String stream, Map<String, String> payload) {
        return redis.opsForStream().add(stream, payload);
    }

    public List<MapRecord<String, Object, Object>> readGroup(
            String stream, String group, String consumer, int count, Duration block) {
        return redis.opsForStream().read(
                Consumer.from(group, consumer),
                StreamReadOptions.empty().count(count).block(block),
                StreamOffset.create(stream, ReadOffset.lastConsumed()));
    }

    public void ack(String stream, String group, RecordId id) {
        redis.opsForStream().acknowledge(stream, group, id);
    }

    // ---------- Pub/Sub ----------

    public void publish(String channel, String message) {
        redis.convertAndSend(channel, message);
    }

    public static Map<String, String> payload(String... kv) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }
}
