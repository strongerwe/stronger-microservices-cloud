package io.stronger.redis.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Redis 组件开关与键前缀配置
 *
 * <p>类型：record；源文件：StrongerRedisProperties.java</p>
 * <p>创建时间：2026/12/27 21:04</p>
 *
 * @param enabled 是否启用 Stronger Redis 自动装配。
 * @param keyPrefix 缓存键和默认分布式锁键的前缀，包含分隔符。
 * @param lockEnabled 是否启用默认 Redisson 客户端和分布式锁切面。
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@ConfigurationProperties("stronger.redis")
public record StrongerRedisProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("") String keyPrefix,
        @DefaultValue("true") boolean lockEnabled) {

    String prefix(final String key) {
        return key == null ? null : keyPrefix + key;
    }

    String unprefix(final String key) {
        return key != null && key.startsWith(keyPrefix) ? key.substring(keyPrefix.length()) : key;
    }
}
