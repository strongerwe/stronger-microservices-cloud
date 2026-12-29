package io.stronger.redis.serializer;

import com.alibaba.fastjson2.TypeReference;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证 Redis 序列化器的类型元数据和泛型读取
 *
 * <p>类型：class；源文件：FastJson2JsonRedisSerializerTest.java</p>
 * <p>创建时间：2026/12/27 20:43</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
class FastJson2JsonRedisSerializerTest {

    @Test
    void readsNestedGenericsWithoutEmbeddedClassNames() {
        var type = new TypeReference<Map<String, List<Item>>>() {};
        var serializer = new FastJson2JsonRedisSerializer<>(type);
        byte[] json = """
                {"items":[{"name":"测试"}]}
                """.getBytes(UTF_8);

        assertEquals(Map.of("items", List.of(new Item("测试"))), serializer.deserialize(json));
    }

    @Test
    void readsMapTypeMetadataWithoutTreatingItAsAListValue() {
        var writer = new FastJson2JsonRedisSerializer<>(Object.class);
        var reader = new FastJson2JsonRedisSerializer<>(new TypeReference<Map<String, List<Item>>>() {});
        var items = new LinkedHashMap<String, List<Item>>();
        items.put("items", List.of(new Item("示例")));

        assertEquals(items, reader.deserialize(writer.serialize(items)));
        assertEquals(items, reader.deserialize(writer.serialize(Map.copyOf(items))));
        var listReader = new FastJson2JsonRedisSerializer<>(new TypeReference<List<Map<String, List<Item>>>>() {});
        assertEquals(List.of(items), listReader.deserialize(writer.serialize(List.of(items))));
    }

    @Test
    void readsJacksonTypeReferenceWithFastJson() {
        var type = new com.fasterxml.jackson.core.type.TypeReference<List<Item>>() {};
        var serializer = new FastJson2JsonRedisSerializer<>(type);

        assertEquals(List.of(new Item("a")), serializer.deserialize("[{\"name\":\"a\"}]".getBytes(UTF_8)));
    }

    @Test
    void readsValuesWrittenWithObjectSerializer() {
        var writer = new FastJson2JsonRedisSerializer<>(Object.class);
        var reader = new FastJson2JsonRedisSerializer<>(new TypeReference<List<Item>>() {});
        var items = List.of(new Item("a"), new Item("b"));

        assertEquals(items, reader.deserialize(writer.serialize(items)));
        assertNull(reader.deserialize(null));
        assertNull(reader.deserialize(writer.serialize(null)));
    }

    /**
     * 泛型容器中的测试元素
     *
     * <p>类型：record；源文件：FastJson2JsonRedisSerializerTest.java</p>
     * <p>创建时间：2026/12/27 20:43</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    record Item(String name) {
    }
}
