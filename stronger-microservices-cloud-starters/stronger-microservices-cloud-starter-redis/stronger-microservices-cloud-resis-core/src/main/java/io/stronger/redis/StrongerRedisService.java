package io.stronger.redis;


import com.alibaba.fastjson2.TypeReference;
import io.stronger.redis.serializer.FastJson2JsonRedisSerializer;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * 框架自定义封装redis操作方法
 *
 * <p>类型：class；源文件：StrongerRedisService.java</p>
 * <p>创建时间：2026/12/27 20:19</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
public class StrongerRedisService {

    protected final RedisTemplate<String, Object> redisTemplate;
    protected final StringRedisTemplate stringRedisTemplate;

    public StrongerRedisService(final RedisTemplate<String, Object> redisTemplate,
                                final StringRedisTemplate stringRedisTemplate) {
        this.redisTemplate = redisTemplate;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 获取缓存结果
     *
     * @param key key
     * @return {@link String }
     */
    public String get(final String key) {
        return stringRedisTemplate.boundValueOps(key).get();
    }

    /**
     * 设置字符串缓存
     *
     * @param key   关键
     * @param value 价值
     */
    public void set(final String key, final String value) {
        stringRedisTemplate.opsForValue().set(key, value);
    }

    /**
     * 设置字符串缓存
     *
     * @param key      关键
     * @param value    价值
     * @param timeout  超时
     * @param timeUnit 时间单位
     */
    public void set(final String key, final String value, final Long timeout, final TimeUnit timeUnit) {
        stringRedisTemplate.opsForValue().set(key, value, timeout, timeUnit);
    }

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key   缓存的键值
     * @param value 缓存的值
     */
    public <T> void setCacheObject(final String key, final T value) {
        redisTemplate.opsForValue().set(key, value);
    }

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key      缓存的键值
     * @param value    缓存的值
     * @param timeout  时间
     * @param timeUnit 时间颗粒度
     */
    public <T> void setCacheObject(final String key, final T value, final Long timeout, final TimeUnit timeUnit) {
        redisTemplate.opsForValue().set(key, value, timeout, timeUnit);
    }

    /**
     * 设置有效时间
     *
     * @param key     Redis键
     * @param timeout 超时时间
     * @return true=设置成功；false=设置失败
     */
    public boolean expire(final String key, final long timeout) {
        return expire(key, timeout, TimeUnit.SECONDS);
    }

    /**
     * 设置有效时间
     *
     * @param key     Redis键
     * @param timeout 超时时间
     * @param unit    时间单位
     * @return true=设置成功；false=设置失败
     */
    public boolean expire(final String key, final long timeout, final TimeUnit unit) {
        return redisTemplate.expire(key, timeout, unit);
    }

    /**
     * 获取有效时间
     *
     * @param key Redis键
     * @return 有效时间
     */
    public long getExpire(final String key) {
        return redisTemplate.getExpire(key);
    }

    /**
     * 判断 key是否存在
     *
     * @param key 键
     * @return true 存在 false不存在
     */
    public Boolean hasKey(final String key) {
        return redisTemplate.hasKey(key);
    }

    /**
     * 设置json
     *
     * @param key   关键
     * @param value 价值
     * @param ttl   ttl
     */
    public <T> void setJson(final String key, final T value, final Duration ttl) {
        Objects.requireNonNull(value, "value");
        requireTtl(ttl);
        byte[] bytes = new FastJson2JsonRedisSerializer<>(Object.class).serialize(value);
        Objects.requireNonNull(bytes, "value");
        stringRedisTemplate.opsForValue().set(key, new String(bytes, StandardCharsets.UTF_8), ttl);
    }

    /**
     * 得到json
     *
     * @param key  关键
     * @param type 类型
     * @return {@link T }
     */
    public <T> T getJson(final String key, final Class<T> type) {
        return readJson(stringRedisTemplate.opsForValue().get(key), new FastJson2JsonRedisSerializer<>(type));
    }

    /**
     * 得到json
     *
     * @param key  关键
     * @param type 类型
     * @return {@link T }
     */
    public <T> T getJson(final String key, final TypeReference<T> type) {
        return readJson(stringRedisTemplate.opsForValue().get(key), new FastJson2JsonRedisSerializer<>(type));
    }

    private static void requireTtl(final Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.toMillis() <= 0) {
            throw new IllegalArgumentException("JSON 缓存 TTL 必须至少为 1 毫秒");
        }
    }

    private static <T> T readJson(final String json, final FastJson2JsonRedisSerializer<T> serializer) {
        return serializer.deserialize(json == null ? null : json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 写入单个 Hash 字段，字段已存在时覆盖原值。
     */
    public void setHash(final String key, final String field, final Object value) {
        redisTemplate.opsForHash().put(key, field, value);
    }

    /**
     * 仅在 Hash 字段不存在时写入。
     *
     * @return 写入成功返回 true，字段已存在返回 false，管道或事务中可能返回 null
     */
    public Boolean setHashIfAbsent(final String key, final String field, final Object value) {
        return redisTemplate.opsForHash().putIfAbsent(key, field, value);
    }

    /**
     * 读取单个 Hash 字段，键或字段不存在时返回 null。
     *
     * @param <T> 字段值经 RedisTemplate 反序列化后的类型
     */
    public <T> T getHash(final String key, final String field) {
        return redisTemplate.<String, T>opsForHash().get(key, field);
    }

    /**
     * 批量写入 Hash 字段，保留未指定的字段和键的过期时间。空 Map 不执行写入。
     */
    public void setHashAll(final String key, final Map<String, ?> values) {
        redisTemplate.opsForHash().putAll(key, values);
    }

    /**
     * 按字段的迭代顺序批量读取，重复字段保留，缺失字段对应的位置返回 null。
     *
     * @param <T> 字段值类型，混合类型时使用 Object
     */
    public <T> List<T> getHashValues(final String key, final Collection<String> fields) {
        return redisTemplate.<String, T>opsForHash().multiGet(key, fields);
    }

    /**
     * 读取 Hash 的全部字段和值，键不存在时返回空 Map。
     *
     * @param <T> 字段值类型，混合类型时使用 Object
     */
    public <T> Map<String, T> getHashAll(final String key) {
        return redisTemplate.<String, T>opsForHash().entries(key);
    }
}
