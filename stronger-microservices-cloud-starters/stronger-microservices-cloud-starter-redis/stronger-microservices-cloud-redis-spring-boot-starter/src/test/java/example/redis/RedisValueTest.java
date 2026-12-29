package example.redis;

import com.alibaba.fastjson2.TypeReference;
import io.stronger.redis.StrongerRedisService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 独立消费应用的目标类型与存量数据回读测试
 *
 * <p>类型：class；源文件：RedisValueTest.java</p>
 * <p>创建时间：2026/12/29 22:46</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/29
 */
@EnabledIfSystemProperty(named = "stronger.redis.test.port", matches = "[0-9]+")
class RedisValueTest {

    private final String prefix = "value:" + UUID.randomUUID() + ":";
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RedisStarterTest.Application.class)
            .withPropertyValues("spring.data.redis.repositories.enabled=false",
                    "spring.data.redis.host=127.0.0.1",
                    "spring.data.redis.port=" + System.getProperty("stronger.redis.test.port"),
                    "stronger.redis.key-prefix=" + prefix);

    @Test
    void readsExternalOrder() {
        runner.run(context -> {
            final var redis = context.getBean(StrongerRedisService.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final var order = new Order("42");
            try {
                redis.setHash("orders", "42", order);
                final Order result = redis.getHash("orders", "42", Order.class);
                assertThat(result).isEqualTo(order);
                redis.setCacheObject("order", order);
                assertThat(redis.getCacheObject("order", Order.class)).isEqualTo(order);
                assertThat(redis.getCacheObject("missing", Order.class)).isNull();
                assertThat(redis.getHash("orders", "missing", Order.class)).isNull();
                assertThat(redis.getHashAll("orders", Order.class)).containsEntry("42", order);
                assertThat(redis.getHashValues("orders", List.of("42", "missing", "42"), Order.class))
                        .isEqualTo(Arrays.asList(order, null, order));
                assertThat(redis.getHashValues("orders", List.of(), Order.class)).isEmpty();
                assertThat(redis.getHashAll("missing", Order.class)).isEmpty();
            } finally {
                raw.delete(List.of(prefix + "orders", prefix + "order"));
            }
        });
    }

    @Test
    void restoresNestedGenericElementsFromAllReadPaths() {
        runner.run(context -> {
            final var redis = context.getBean(StrongerRedisService.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final var type = new TypeReference<Map<String, List<Order>>>() {};
            final var page = Map.of("items", List.of(new Order("42")));
            try {
                redis.setCacheObject("page", page);
                redis.setHash("pages", "a", page);
                assertThat(redis.getCacheObject("page", type).get("items").getFirst().id()).isEqualTo("42");
                assertThat(redis.getHash("pages", "a", type)).isEqualTo(page);
                assertThat(redis.getHashAll("pages", type)).containsEntry("a", page);
                assertThat(redis.getHashValues("pages", List.of("a", "b", "a"), type))
                        .isEqualTo(Arrays.asList(page, null, page));
            } finally {
                raw.delete(List.of(prefix + "page", prefix + "pages"));
            }
        });
    }

    @Test
    void readsOldBytesWithoutRefreshingTtlAndRejectsMalformedFields() {
        runner.run(context -> {
            final var redis = context.getBean(StrongerRedisService.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final String key = prefix + "old";
            final String sample = "{\"@type\":\"com.example.orders.Review$Order\",\"id\":\"42\"}";
            try {
                raw.opsForHash().put(key, "a", sample);
                raw.opsForHash().put(key, "b", "{\"id\":\"43\"}");
                raw.expire(key, 2, TimeUnit.MINUTES);
                final Long ttl = raw.getExpire(key, TimeUnit.MILLISECONDS);
                assertThat(redis.getHashValues("old", List.of("b", "a"), Order.class))
                        .containsExactly(new Order("43"), new Order("42"));
                assertThat(raw.opsForHash().get(key, "a")).isEqualTo(sample);
                assertThat(raw.getExpire(key, TimeUnit.MILLISECONDS)).isPositive().isLessThanOrEqualTo(ttl);
                // 字节是合法 JSON，但与本次请求的字段类型不匹配。
                redis.setHash("old", "number", 42);
                redis.setHash("old", "wrong", "not-an-integer");
                assertThatThrownBy(() -> redis.getHashValues("old", List.of("number", "wrong"), Integer.class))
                        .isInstanceOf(SerializationException.class).hasMessageNotContaining("not-an-integer");
                raw.opsForHash().put(key, "bad", "blue");
                assertThatThrownBy(() -> redis.getHashValues("old", List.of("a", "bad"), Order.class))
                        .isInstanceOf(SerializationException.class);
                assertThatThrownBy(() -> redis.getHashAll("old", Order.class))
                        .isInstanceOf(SerializationException.class);
                assertThat(raw.opsForHash().get(key, "bad")).isEqualTo("blue");
            } finally {
                raw.delete(key);
            }
        });
    }

    @Test
    void respectsCustomValueDecoderBeforeConvertingToTheRequestedType() {
        runner.withBean("strongerRedisValueSerializer", RedisSerializer.class, RedisSerializer::string)
                .run(context -> {
                    final var redis = context.getBean(StrongerRedisService.class);
                    final var raw = context.getBean(StringRedisTemplate.class);
                    try {
                        redis.setHash("colors", "primary", "blue");
                        redis.setCacheObject("color", "blue");
                        assertThat(raw.opsForHash().get(prefix + "colors", "primary")).isEqualTo("blue");
                        assertThat(redis.getHash("colors", "primary", String.class)).isEqualTo("blue");
                        assertThat(redis.getCacheObject("color", String.class)).isEqualTo("blue");
                    } finally {
                        raw.delete(List.of(prefix + "colors", prefix + "color"));
                    }
                });
    }

    @Test
    void deletesOnlyTheSpecifiedFieldsAndPrefixedKey() {
        runner.run(context -> {
            final var redis = context.getBean(StrongerRedisService.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final String key = "hash:" + UUID.randomUUID();
            try {
                raw.opsForValue().set(key, "other");
                redis.setHashAll(key, Map.of("a", 1, "b", 2, "c", 3));
                assertThat(redis.expire(key, 1, TimeUnit.MINUTES)).isTrue();
                assertThat(redis.hasHashKey(key, "a")).isTrue();
                assertThat(redis.deleteHash(key)).isZero();
                assertThat(redis.deleteHash(key, "a", "b", "missing")).isEqualTo(2L);
                assertThat(redis.hasHashKey(key, "a")).isFalse();
                assertThat(redis.deleteHash(key, "a")).isZero();
                assertThat(redis.getHash(key, "c", Integer.class)).isEqualTo(3);
                assertThat(redis.getExpire(key)).isPositive();
                assertThat(redis.delete(key)).isTrue();
                assertThat(redis.delete(key)).isFalse();
                assertThat(raw.opsForValue().get(key)).isEqualTo("other");
            } finally {
                raw.delete(List.of(key, prefix + key));
            }
        });
    }

    @Test
    void ttlValidationPreservesExistingValues() {
        runner.run(context -> {
            final var redis = context.getBean(StrongerRedisService.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            try {
                assertThat(redis.expire("missing", 30)).isFalse();
                redis.set("text", "original", 120L, TimeUnit.SECONDS);
                final Long ttl = raw.getExpire(prefix + "text", TimeUnit.MILLISECONDS);
                assertThatThrownBy(() -> redis.expire("text", 0)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> redis.expire("text", 1, null)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> redis.set("text", "new", -1L, TimeUnit.DAYS))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> redis.setCacheObject("text", 1, 999L, TimeUnit.MICROSECONDS))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> redis.setJson("text", 1, Duration.ofSeconds(Long.MAX_VALUE)))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThat(redis.get("text")).isEqualTo("original");
                assertThat(raw.getExpire(prefix + "text", TimeUnit.MILLISECONDS)).isPositive().isLessThanOrEqualTo(ttl);
                redis.setCacheObject("object", 42, 60L, TimeUnit.SECONDS);
                assertThat(redis.getCacheObject("object", Integer.class)).isEqualTo(42);
                assertThat(redis.getExpire("object")).isPositive();
                redis.setJson("json", 42, Duration.ofMinutes(1));
                assertThat(redis.getJson("json", Integer.class)).isEqualTo(42);
                assertThat(redis.getExpire("json")).isPositive();
            } finally {
                raw.delete(List.of(prefix + "text", prefix + "object", prefix + "json"));
            }
        });
    }

    /**
     * 框架包外的订单缓存样本
     *
     * <p>类型：record；源文件：RedisValueTest.java</p>
     * <p>创建时间：2026/12/29 22:46</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/29
     */
    record Order(String id) {}
}
