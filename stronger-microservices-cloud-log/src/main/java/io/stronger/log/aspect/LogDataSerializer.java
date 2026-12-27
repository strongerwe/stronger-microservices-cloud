package io.stronger.log.aspect;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.filter.Filter;
import com.alibaba.fastjson2.filter.PropertyFilter;
import io.stronger.log.filter.PropertyPreExcludeFilter;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 每次调用独立创建，入参和响应共用一套字段排除规则。
 *
 * <p>类型：class；源文件：LogDataSerializer.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
final class LogDataSerializer {
    private static final Logger log = LoggerFactory.getLogger(LogDataSerializer.class);
    private static final String[] EXCLUDE_PROPERTIES = {"password", "oldPassword", "newPassword", "confirmPassword"};
    private final PropertyPreExcludeFilter names;
    private final Filter[] filters;

    LogDataSerializer(String[] excludes) {
        names = new PropertyPreExcludeFilter().addExcludes(EXCLUDE_PROPERTIES).addExcludes(excludes);
        // 表单对象也可能包含上传文件，序列化字段时同样过滤。
        PropertyFilter fields = (object, name, field) -> field == null || !isFilterObject(field);
        filters = new Filter[]{names, fields};
    }

    String requestParams(JoinPoint joinPoint, HttpServletRequest request) {
        StringJoiner params = new StringJoiner(" ");
        Map<String, String[]> query = request == null ? Map.of() : request.getParameterMap();
        if (!query.isEmpty()) {
            Map<String, String> values = new LinkedHashMap<>();
            query.forEach((name, items) -> values.put(name, String.join(",", items)));
            appendJson(params, values);
        }

        Object[] args = joinPoint.getArgs();
        Parameter[] parameters = ((MethodSignature) joinPoint.getSignature()).getMethod().getParameters();
        for (int i = 0; i < args.length; i++) {
            Parameter parameter = parameters[i];
            if (names.getExcludes().contains(parameter.getName())) {
                continue;
            }
            // 查询和表单参数已记录时，仍保留独立的请求体、路径变量和分段数据。
            if (query.isEmpty() || parameter.isAnnotationPresent(RequestBody.class)
                    || parameter.isAnnotationPresent(PathVariable.class) || parameter.isAnnotationPresent(RequestPart.class)) {
                appendJson(params, args[i]);
            }
        }
        return params.toString();
    }

    private void appendJson(StringJoiner params, Object value) {
        String json = toJson(value);
        if (json != null) {
            params.add(json);
        }
    }

    String toJson(Object value) {
        try {
            if (value == null || isFilterObject(value)) {
                return null;
            }
            return JSON.toJSONString(value, filters, JSONWriter.Feature.ReferenceDetection);
        } catch (Exception ex) {
            log.debug("跳过无法序列化的操作日志参数，类型 {}", value.getClass().getName(), ex);
            return null;
        }
    }

    private boolean isFilterObject(Object value) {
        return switch (value) {
            case Object[] array -> Arrays.stream(array).anyMatch(this::isInfrastructure);
            case Collection<?> collection -> collection.stream().anyMatch(this::isInfrastructure);
            case Map<?, ?> map -> map.values().stream().anyMatch(this::isInfrastructure);
            default -> isInfrastructure(value);
        };
    }

    private boolean isInfrastructure(Object value) {
        return value instanceof MultipartFile || value instanceof Part || value instanceof ServletRequest
                || value instanceof ServletResponse || value instanceof BindingResult;
    }
}
