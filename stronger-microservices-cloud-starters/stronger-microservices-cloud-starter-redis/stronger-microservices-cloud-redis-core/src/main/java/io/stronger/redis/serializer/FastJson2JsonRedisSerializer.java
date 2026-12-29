package io.stronger.redis.serializer;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.TypeReference;
import com.alibaba.fastjson2.util.TypeUtils;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;

/**
 * Redis使用FastJson序列化
 *
 * <p>类型：class；源文件：FastJson2JsonRedisSerializer.java</p>
 * <p>创建时间：2026/12/27 20:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
public class FastJson2JsonRedisSerializer<T> implements RedisSerializer<T> {

    public static final Charset DEFAULT_CHARSET = StandardCharsets.UTF_8;

    // 兼容旧缓存的 @type，仅对 Fastjson2 内置基础类型和项目类型启用自动识别。
    private static final JSONReader.AutoTypeBeforeHandler AUTO_TYPE_FILTER =
            JSONReader.autoTypeFilter(true, "io.stronger.");

    // 保留集合元素、Map 值等泛型信息，读取不带 @type 的 JSON 时也能还原目标类型。
    private final Type type;

    public FastJson2JsonRedisSerializer(final Class<T> clazz) {
        this.type = Objects.requireNonNull(clazz, "clazz");
    }

    public FastJson2JsonRedisSerializer(final TypeReference<T> typeReference) {
        this.type = Objects.requireNonNull(typeReference, "typeReference").getType();
    }

    public FastJson2JsonRedisSerializer(final com.fasterxml.jackson.core.type.TypeReference<T> typeReference) {
        this.type = Objects.requireNonNull(typeReference, "typeReference").getType();
    }

    @Override
    public byte[] serialize(final T t) throws SerializationException {
        if (t == null) {
            return new byte[0];
        }
        return JSON.toJSONString(t, JSONWriter.Feature.WriteClassName).getBytes(DEFAULT_CHARSET);
    }

    @Override
    public T deserialize(final byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            // 直接读取 Map<String, V> 会把 @type 当成 V，先用过滤器解析类型信息。
            if (type instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw
                    && (Map.class.isAssignableFrom(raw) || Collection.class.isAssignableFrom(raw))) {
                final Object value = JSON.parseObject(bytes, Object.class, AUTO_TYPE_FILTER);
                return TypeUtils.cast(value, type);
            }
            return JSON.parseObject(bytes, type, AUTO_TYPE_FILTER);
        } catch (final RuntimeException ex) {
            throw new SerializationException("无法解码 Redis 缓存值", ex);
        }
    }
}
