package io.stronger.redis.autoconfigure;

import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * 为 Redis 顶层键添加前缀的 UTF-8 序列化器
 *
 * <p>类型：class；源文件：PrefixedKeySerializer.java</p>
 * <p>创建时间：2026/12/27 21:04</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
final class PrefixedKeySerializer extends StringRedisSerializer {

    private final StrongerRedisProperties properties;

    PrefixedKeySerializer(final StrongerRedisProperties properties) {
        this.properties = properties;
    }

    @Override
    public byte[] serialize(final String key) {
        return super.serialize(properties.prefix(key));
    }

    @Override
    public String deserialize(final byte[] bytes) {
        return properties.unprefix(super.deserialize(bytes));
    }
}
