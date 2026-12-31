package io.stronger.dict.web;

import com.fasterxml.jackson.annotation.JsonView;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ser.std.BeanSerializerBase;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.json.MappingJacksonValue;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * 使用本次 MVC 转换器的实际映射在可见的 JSON 编码旁追加标签
 *
 * <p>类型：class；源文件：JacksonAppend.java</p>
 * <p>创建时间：2026/12/30 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
final class JacksonAppend {

    private final ObjectMapper mapper;
    private final JsonNode root;
    private final JsonNode rows;
    private final Map<Class<?>, Map<String, String>> names = new HashMap<>();

    JacksonAppend(final Object body, final Object data, final MethodParameter method,
                  final Class<?> converterType, final MediaType mediaType, final RequestMappingHandlerAdapter adapter) {
        if (converterType != MappingJackson2HttpMessageConverter.class
                || method.hasMethodAnnotation(JsonView.class) || body instanceof MappingJacksonValue) {
            throw new IllegalArgumentException("APPEND 仅支持无视图和动态过滤的标准 Jackson JSON 响应");
        }
        // Boot 在应用转换器后还会注册 MVC 默认实例。按 MVC 顺序匹配能写入当前响应的实例。
        final var candidates = adapter.getMessageConverters().stream()
                .filter(candidate -> candidate.getClass() == converterType)
                .map(MappingJackson2HttpMessageConverter.class::cast)
                .filter(candidate -> candidate.canWrite(body.getClass(), mediaType)).toList();
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("APPEND 找不到匹配的 Jackson 转换器");
        }
        final var converter = candidates.getFirst();
        if (candidates.size() > 1 && converter != adapter.getApplicationContext()
                .getBeanProvider(MappingJackson2HttpMessageConverter.class).getIfUnique()) {
            throw new IllegalArgumentException("APPEND 无法唯一确定 Jackson 转换器");
        }
        if (!converter.getObjectMappersForType(body.getClass()).isEmpty()
                || !converter.getObjectMappersForType(ObjectNode.class).isEmpty()
                || !converter.getObjectMappersForType(ArrayNode.class).isEmpty()) {
            throw new IllegalArgumentException("APPEND 不支持按类型切换 Jackson 映射");
        }
        mapper = converter.getObjectMapper();
        final String path = body == data ? null : properties(body.getClass()).get("data");
        if (body != data && path == null) {
            throw new IllegalArgumentException("APPEND 无法识别包装中的 data 属性");
        }
        root = mapper.valueToTree(body);
        rows = path == null ? root : root.path(path);
        if (data instanceof List<?> list && (!rows.isArray() || rows.size() != list.size())) {
            throw new IllegalArgumentException("APPEND 无法匹配列表位置");
        }
    }

    void collect(final Object row, final int index, final List<DictMapping> mappings, final DictBatch batch) {
        if (mappings.isEmpty()) {
            return;
        }
        final JsonNode node = rows.isArray() ? rows.get(index) : rows;
        if (!(node instanceof ObjectNode object)) {
            throw new IllegalArgumentException("APPEND 无法匹配 " + row.getClass().getName());
        }
        final var fields = names.computeIfAbsent(row.getClass(), this::properties);
        final var targets = new HashSet<String>();
        for (final var mapping : mappings) {
            final String source = fields.get(mapping.name());
            if (source == null || !object.has(source)) {
                continue;
            }
            final var key = mapping.read(row);
            final JsonNode visible = object.get(source);
            if (key.code() == null ? !visible.isNull() : !key.code().equals(visible.textValue())) {
                continue;
            }
            final String target = mapping.target().isEmpty() ? source + "Label" : mapping.target();
            if (object.has(target) || !targets.add(target)) {
                throw new IllegalArgumentException(row.getClass().getName() + "." + target + " JSON 标签重名");
            }
            batch.add(key, label -> object.put(target, label));
        }
    }

    private Map<String, String> properties(final Class<?> type) {
        final var config = mapper.getSerializationConfig();
        final BeanDescription bean = config.introspect(mapper.constructType(type));
        try {
            if (config.getAnnotationIntrospector().findFilterId(bean.getClassInfo()) != null
                    || !(mapper.getSerializerProviderInstance().findValueSerializer(type) instanceof BeanSerializerBase)) {
                throw new IllegalArgumentException("APPEND 无法保证 " + type.getName() + " 的输出规则");
            }
        } catch (final JsonMappingException cause) {
            throw new IllegalArgumentException("APPEND 无法获取 " + type.getName() + " 的序列化配置", cause);
        }
        final var properties = new HashMap<String, String>();
        for (final var property : bean.findProperties()) {
            if (property.couldSerialize()) {
                properties.put(property.getInternalName(), property.getName());
            }
        }
        return properties;
    }

    Object result() {
        return root;
    }
}
