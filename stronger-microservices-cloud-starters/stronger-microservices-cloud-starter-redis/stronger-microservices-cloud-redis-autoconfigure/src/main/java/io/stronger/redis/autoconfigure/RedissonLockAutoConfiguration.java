package io.stronger.redis.autoconfigure;

import io.stronger.redis.aspect.RedissonLockAspect;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

/**
 * Redisson 分布式锁客户端与切面自动配置
 *
 * <p>类型：class；源文件：RedissonLockAutoConfiguration.java</p>
 * <p>创建时间：2026/12/27 21:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@ConditionalOnClass({RedissonClient.class, RedissonLockAspect.class, Aspect.class})
@ConditionalOnProperty(prefix = "stronger.redis", name = {"enabled", "lock-enabled"},
        havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(prefix = "spring.aop", name = "auto", havingValue = "true", matchIfMissing = true)
@ConditionalOnMissingBean(RedissonLockAspect.class)
@EnableConfigurationProperties(StrongerRedisProperties.class)
public class RedissonLockAutoConfiguration {

    @Bean(destroyMethod = "shutdown")
    @Lazy
    @ConditionalOnBean(RedisConnectionDetails.class)
    @ConditionalOnMissingBean
    RedissonClient strongerRedissonClient(final RedisConnectionDetails connection,
                                          final RedisProperties redis,
                                          final StrongerRedisProperties properties) {
        return Redisson.create(RedissonClientConfiguration.create(connection, redis, properties));
    }

    @Bean
    @ConditionalOnBean(RedissonClient.class)
    RedissonLockAspect redissonLockAspect(@Lazy final RedissonClient client) {
        return new RedissonLockAspect(client);
    }
}
