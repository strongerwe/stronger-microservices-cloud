package io.stronger.log.aspect;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.filter.Filter;
import com.alibaba.fastjson2.filter.PropertyFilter;
import io.stronger.log.filter.PropertyPreExcludeFilter;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotatedMethod;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.stream.BaseStream;

/**
 * 按一次调用的实际参数绑定过滤日志，入参和响应共用相同的排除规则
 *
 * <p>类型：class；源文件：LogDataSerializer.java</p>
 * <p>创建时间：2026/12/26 23:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/26
 */
final class LogDataSerializer {
    private static final Logger log = LoggerFactory.getLogger(LogDataSerializer.class);
    // 与 Spring MVC 的 HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE 对应，避免引入 MVC 依赖。
    private static final String ROUTE_PATTERN = "org.springframework.web.servlet.HandlerMapping.bestMatchingPattern";
    private final PropertyPreExcludeFilter names = new PropertyPreExcludeFilter()
            .addExcludes("password", "oldPassword", "newPassword", "confirmPassword");
    private final Filter[] filters = {names, (PropertyFilter) (object, name, value) -> !skipValue(value)};
    private final String traceId;
    private final MethodParameter[] parameters;
    private final boolean[] excluded;
    private boolean hidePath;

    LogDataSerializer(final Method method, final Object[] args, final String[] excludes, final String traceId) {
        this.traceId = traceId;
        names.addExcludes(excludes);
        parameters = new AnnotatedMethod(method).getMethodParameters();
        excluded = new boolean[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            excluded[i] = exclude(parameters[i], args[i]);
        }
    }

    private boolean exclude(final MethodParameter parameter, final Object value) {
        if (parameter.hasParameterAnnotation(RequestHeader.class) || parameter.hasParameterAnnotation(CookieValue.class)) {
            return true;
        }
        final var path = parameter.getParameterAnnotation(PathVariable.class);
        final var query = parameter.getParameterAnnotation(RequestParam.class);
        final var part = parameter.getParameterAnnotation(RequestPart.class);
        // Spring 合并注解将 value 与 name 别名同步，包括接口声明上的绑定。
        String name = "";
        if (path != null) {
            name = path.name();
        } else if (query != null) {
            name = query.name();
        } else if (part != null) {
            name = part.name();
        }
        final var arg = parameter.getParameter();
        final String javaName = arg.isNamePresent() ? arg.getName() : "";
        final boolean hidden = names.getExcludes().contains(javaName) || names.getExcludes().contains(name);
        if (hidden && StringUtils.hasText(name)) {
            // 查询或表单映射中的同一个值可能使用不同于形参的名称。
            names.addExcludes(name);
        }
        final boolean unknown = !arg.isNamePresent() && !StringUtils.hasText(name);
        if (path != null && (hidden || unknown || Map.class.isAssignableFrom(arg.getType()))) {
            hidePath = true;
        }
        return hidden || (unknown && value != null && BeanUtils.isSimpleProperty(value.getClass()));
    }

    String requestUrl(final HttpServletRequest request, final boolean recordRequest) {
        if (recordRequest && !hidePath) {
            return request.getRequestURI();
        }
        final Object pattern = request.getAttribute(ROUTE_PATTERN);
        return pattern instanceof String route ? route : null;
    }

    String requestParams(final Object[] args, final HttpServletRequest request) {
        final StringJoiner params = new StringJoiner(" ");
        final Map<String, String[]> query = request == null ? Map.of() : request.getParameterMap();
        if (!query.isEmpty()) {
            final Map<String, String> values = new LinkedHashMap<>();
            query.forEach((name, items) -> {
                if (!names.getExcludes().contains(name)) {
                    values.put(name, String.join(",", items));
                }
            });
            appendJson(params, values);
        }
        for (int i = 0; i < args.length; i++) {
            if (excluded[i]) {
                continue;
            }
            final MethodParameter parameter = parameters[i];
            // 查询和表单已从请求映射中采集，避免重复记录，同时保留独立的请求体和路径变量。
            if (query.isEmpty() || parameter.hasParameterAnnotation(RequestBody.class)
                    || parameter.hasParameterAnnotation(PathVariable.class) || parameter.hasParameterAnnotation(RequestPart.class)) {
                appendJson(params, args[i]);
            }
        }
        return params.toString();
    }

    private void appendJson(final StringJoiner params, final Object value) {
        final String json = toJson(value);
        if (json != null) {
            params.add(json);
        }
    }

    String toJson(final Object value) {
        try {
            return value == null || skipValue(value) ? null
                    : JSON.toJSONString(value, filters, JSONWriter.Feature.ReferenceDetection);
        } catch (Exception ex) {
            log.debug("操作日志[{}]跳过不可序列化的值，异常类型={}", traceId, ex.getClass().getName());
            return null;
        }
    }

    private static boolean skipValue(final Object value) {
        return skipValue(value, 0);
    }

    private static boolean skipValue(final Object value, final int depth) {
        // 数组和集合元素没有属性名，不能仅依靠 Fastjson 的字段过滤器。
        if (depth > 32 || isInfrastructure(value)) {
            return true;
        }
        return switch (value) {
            case null -> false;
            case Optional<?> optional -> skipValue(optional.orElse(null), depth + 1);
            case Map<?, ?> map -> !map.isEmpty() && map.values().stream().allMatch(LogDataSerializer::isInfrastructure);
            case Object[] array -> Arrays.stream(array).anyMatch(item -> skipValue(item, depth + 1));
            case Collection<?> collection -> collection.stream().anyMatch(item -> skipValue(item, depth + 1));
            default -> false;
        };
    }

    private static boolean isInfrastructure(final Object value) {
        return value instanceof MultipartFile || value instanceof Part || value instanceof ServletRequest
                || value instanceof ServletResponse || value instanceof BindingResult || value instanceof Throwable
                || value instanceof HttpHeaders || value instanceof Cookie || value instanceof Resource
                || value instanceof InputStream || value instanceof OutputStream || value instanceof Reader
                || value instanceof Writer || value instanceof BaseStream<?, ?>;
    }
}
