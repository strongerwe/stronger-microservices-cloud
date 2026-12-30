package io.stronger.context.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.regex.Pattern;

/**
 * 配置同步请求上下文及跟踪头读写策略
 *
 * <p>类型：record；源文件：StrongerContextProperties.java</p>
 * <p>创建时间：2026/12/30 12:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@ConfigurationProperties("stronger.context")
public record StrongerContextProperties(
        /* 是否在 Servlet 应用中装配请求上下文。 */
        @DefaultValue("true") boolean enabled,
        /* 请求和响应共用的专用跟踪头名。 */
        @DefaultValue("X-Trace-Id") String traceIdHeader,
        /* 仅在可信入口已清洗并重写跟踪头时开启。 */
        @DefaultValue("false") boolean acceptIncomingTraceId,
        /* 是否在响应尚未提交且不存在同名头时写入跟踪号。 */
        @DefaultValue("true") boolean writeResponseHeader) {

    private static final Pattern HEADER = Pattern.compile(
            "X-(?:[A-Za-z0-9]+-)*(?:Trace|Request)-Id", Pattern.CASE_INSENSITIVE);

    public StrongerContextProperties {
        if (enabled && (traceIdHeader == null || traceIdHeader.length() > 64 || !HEADER.matcher(traceIdHeader).matches())) {
            throw new IllegalArgumentException(
                    "stronger.context.trace-id-header 必须是 64 位以内的专用跟踪头，如 X-Trace-Id 或 X-Request-Id");
        }
    }
}
