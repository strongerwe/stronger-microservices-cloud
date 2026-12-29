package io.stronger.redis;

import io.stronger.redis.serializer.FastJson2JsonRedisSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 在独立 Redis 实例验证 Hash 字段、批量读取与有效期
 *
 * <p>类型：class；源文件：StrongerRedisServiceTest.java</p>
 * <p>创建时间：2026/12/27 20:50</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@EnabledIfSystemProperty(named = "stronger.redis.test.port", matches = "[0-9]+")
class StrongerRedisServiceTest {
    private static LettuceConnectionFactory connection;
    private static StrongerRedisService service;
    private final String key = "stronger:test:hash:" + UUID.randomUUID();

    @BeforeAll
    static void connect() {
        connection = new LettuceConnectionFactory("127.0.0.1", Integer.getInteger("stronger.redis.test.port"));
        connection.afterPropertiesSet();
        var template = new RedisTemplate<String, Object>();
        template.setConnectionFactory(connection);
        template.setKeySerializer(RedisSerializer.string());
        template.setHashKeySerializer(RedisSerializer.string());
        template.setHashValueSerializer(new FastJson2JsonRedisSerializer<>(Object.class));
        template.afterPropertiesSet();
        service = new StrongerRedisService(template, new StringRedisTemplate(connection));
    }

    @AfterEach
    void removeTestHash() {
        service.redisTemplate.delete(key);
    }

    @AfterAll
    static void disconnect() {
        connection.destroy();
    }

    @Test
    void writesAndUpdatesAnObjectField() {
        assertNull(service.getHash(key, "profile"));
        service.setHash(key, "profile", new Profile("小明"));
        assertEquals(new Profile("小明"), service.getHash(key, "profile"));
        service.setHash(key, "profile", new Profile("小红"));
        assertEquals(new Profile("小红"), service.getHash(key, "profile"));
    }

    @Test
    void onlyInsertsMissingFields() {
        assertTrue(service.setHashIfAbsent(key, "name", "first"));
        assertFalse(service.setHashIfAbsent(key, "name", "second"));
        assertEquals("first", service.getHash(key, "name"));
    }

    @Test
    void mergesFieldsWithoutReplacingTheHashOrResettingItsExpiration() {
        service.setHashAll(key, Map.of("name", "first", "count", 1));
        assertTrue(service.expire(key, 60, TimeUnit.SECONDS));
        service.setHashAll(key, Map.of("name", "second", "active", true));

        assertEquals(Map.of("name", "second", "count", 1, "active", true), service.getHashAll(key));
        assertTrue(service.getExpire(key) > 0);
    }

    @Test
    void readsInFieldOrderIncludingMissingAndRepeatedFields() {
        service.setHashAll(key, Map.of("a", "1", "b", "2"));
        assertEquals(Arrays.asList("2", null, "1", "2"),
                service.getHashValues(key, List.of("b", "missing", "a", "b")));
    }

    @Test
    void emptyBatchesDoNotCreateAKey() {
        service.setHashAll(key, Map.of());
        assertFalse(service.hasKey(key));
        assertTrue(service.getHashValues(key, List.of()).isEmpty());
        assertTrue(service.getHashAll(key).isEmpty());
    }

    /**
     * 框架包内的用户缓存测试样本
     *
     * <p>类型：record；源文件：StrongerRedisServiceTest.java</p>
     * <p>创建时间：2026/12/27 20:50</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    record Profile(String name) {
    }
}
