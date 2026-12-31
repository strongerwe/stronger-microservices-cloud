package io.stronger.dict.web;

import io.stronger.dict.DictResolver;
import io.stronger.dict.annotation.DictOutput;
import io.stronger.dict.annotation.DictTranslate;
import io.stronger.dict.config.DictRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 在标注方法的 JSON 响应写出前完成整批字典解析
 *
 * <p>类型：class；源文件：DictResponseBodyAdvice.java</p>
 * <p>创建时间：2026/12/30 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@ControllerAdvice
public class DictResponseBodyAdvice implements ResponseBodyAdvice<Object> {

    private static final boolean COMMON = ClassUtils.isPresent("io.stronger.common.WrapperResponse",
            DictResponseBodyAdvice.class.getClassLoader());
    private static final boolean JACKSON = ClassUtils.isPresent("com.fasterxml.jackson.databind.ObjectMapper",
            DictResponseBodyAdvice.class.getClassLoader());

    private final DictRegistry registry;
    private final DictResolver resolver;
    private final ObjectProvider<RequestMappingHandlerAdapter> adapters;
    private final ConcurrentMap<Class<?>, List<DictMapping>> properties = new ConcurrentHashMap<>();
    private final ConcurrentMap<Class<?>, List<DictMapping>> appended = new ConcurrentHashMap<>();

    public DictResponseBodyAdvice(final DictRegistry registry, final DictResolver resolver,
                                  final ObjectProvider<RequestMappingHandlerAdapter> adapters) {
        this.registry = registry;
        this.resolver = resolver;
        this.adapters = adapters;
    }

    @Override
    public boolean supports(final MethodParameter returnType,
                            final Class<? extends HttpMessageConverter<?>> converterType) {
        return returnType.hasMethodAnnotation(DictTranslate.class);
    }

    @Override
    public Object beforeBodyWrite(final Object body, final MethodParameter returnType, final MediaType mediaType,
                                  final Class<? extends HttpMessageConverter<?>> converterType,
                                  final ServerHttpRequest request, final ServerHttpResponse response) {
        final var translate = returnType.getMethodAnnotation(DictTranslate.class);
        if (translate == null || body == null || response.getHeaders().getContentDisposition().isAttachment()
                || !(MediaType.APPLICATION_JSON.includes(mediaType)
                || ("application".equals(mediaType.getType()) && mediaType.getSubtype().endsWith("+json")))) {
            return body;
        }
        final Object data = COMMON ? WrapperSupport.data(body) : body;
        if (data == null || data instanceof List<?> list && list.isEmpty()) {
            return body;
        }

        final var batch = new DictBatch();
        final boolean append = translate.output() == DictOutput.APPEND;
        final JacksonAppend json = append ? prepareJson(body, data, returnType, converterType, mediaType) : null;
        final List<?> rows = data instanceof List<?> list ? list : List.of(data);
        int index = 0;
        for (final Object row : rows) {
            if (row != null) {
                final var mappings = (append ? appended : properties).computeIfAbsent(row.getClass(),
                        type -> DictMapping.inspect(type, registry, append));
                if (append) {
                    json.collect(row, index, mappings, batch);
                } else {
                    for (final var mapping : mappings) {
                        batch.add(mapping.read(row), label -> mapping.write(row, label));
                    }
                }
            }
            index++;
        }
        batch.apply(resolver);
        return append ? json.result() : body;
    }

    private JacksonAppend prepareJson(final Object body, final Object data, final MethodParameter returnType,
                                      final Class<?> converterType, final MediaType mediaType) {
        if (!JACKSON) {
            throw new IllegalArgumentException("APPEND 需要标准 Jackson JSON 转换器");
        }
        final var handlers = adapters.stream().toList();
        if (handlers.size() != 1) {
            throw new IllegalArgumentException("APPEND 无法唯一确定 MVC 处理适配器");
        }
        return new JacksonAppend(body, data, returnType, converterType, mediaType, handlers.getFirst());
    }
}
