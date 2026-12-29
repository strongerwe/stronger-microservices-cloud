package io.stronger.redis.autoconfigure;

import io.stronger.redis.StrongerRedisService;
import io.stronger.redis.serializer.FastJson2JsonRedisSerializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

/**
 * Redis 专用模板、序列化器和缓存服务自动配置
 *
 * <p>类型：class；源文件：StrongerRedisAutoConfiguration.java</p>
 * <p>创建时间：2026/12/27 21:04</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@ConditionalOnClass({StrongerRedisService.class, RedisTemplate.class})
@ConditionalOnSingleCandidate(RedisConnectionFactory.class)
@ConditionalOnProperty(prefix = "stronger.redis", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(StrongerRedisProperties.class)
public class StrongerRedisAutoConfiguration {

    @Bean(defaultCandidate = false)
    @ConditionalOnMissingBean(name = "strongerRedisKeySerializer")
    RedisSerializer<String> strongerRedisKeySerializer(final StrongerRedisProperties properties) {
        return new PrefixedKeySerializer(properties);
    }

    @Bean(defaultCandidate = false)
    @ConditionalOnMissingBean(name = "strongerRedisValueSerializer")
    RedisSerializer<Object> strongerRedisValueSerializer() {
        return new FastJson2JsonRedisSerializer<>(Object.class);
    }

    @Bean(defaultCandidate = false)
    @ConditionalOnMissingBean(name = "strongerRedisTemplate")
    RedisTemplate<String, Object> strongerRedisTemplate(
            final RedisConnectionFactory connectionFactory,
            @Qualifier("strongerRedisKeySerializer") final RedisSerializer<String> keys,
            @Qualifier("strongerRedisValueSerializer") final RedisSerializer<?> values) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(keys);
        template.setHashKeySerializer(RedisSerializer.string());
        template.setValueSerializer(values);
        template.setHashValueSerializer(values);
        return template;
    }

    @Bean(defaultCandidate = false)
    @ConditionalOnMissingBean(name = "strongerStringRedisTemplate")
    StringRedisTemplate strongerStringRedisTemplate(
            final RedisConnectionFactory connectionFactory,
            @Qualifier("strongerRedisKeySerializer") final RedisSerializer<String> keys) {
        StringRedisTemplate template = new StringRedisTemplate();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(keys);
        return template;
    }

    @Bean
    @ConditionalOnMissingBean
    StrongerRedisService strongerRedisService(
            @Qualifier("strongerRedisTemplate") final RedisTemplate<String, Object> template,
            @Qualifier("strongerStringRedisTemplate") final StringRedisTemplate stringTemplate) {
        return new StrongerRedisService(template, stringTemplate);
    }
}
