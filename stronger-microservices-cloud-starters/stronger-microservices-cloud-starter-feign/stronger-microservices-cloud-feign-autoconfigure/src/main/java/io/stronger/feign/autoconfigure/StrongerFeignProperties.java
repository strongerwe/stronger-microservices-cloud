package io.stronger.feign.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.regex.Pattern;

/**
 * 配置显式选用的 Feign 客户端
 *
 * <p>类型：record；源文件：StrongerFeignProperties.java</p>
 * <p>创建时间：2026/12/30 14:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@ConfigurationProperties("stronger.feign")
public record StrongerFeignProperties(
        /* 是否启用已选客户端的调用增强。 */
        @DefaultValue("true") boolean enabled,
        /* 是否传播当前同步作用域的跟踪号。 */
        @DefaultValue("true") boolean traceEnabled,
        /* 是否记录每次远程调用的脱敏摘要。 */
        @DefaultValue("true") boolean summaryEnabled,
        /* 与接收方约定的出站跟踪头名。 */
        @DefaultValue("X-Trace-Id") String traceIdHeader) {

    private static final Pattern HEADER = Pattern.compile(
            "X-(?:[A-Za-z0-9]+-)*(?:Trace|Request)-Id", Pattern.CASE_INSENSITIVE);

    public StrongerFeignProperties {
        if (enabled && traceEnabled && (traceIdHeader == null || traceIdHeader.length() > 64
                || !HEADER.matcher(traceIdHeader).matches())) {
            throw new IllegalArgumentException("stronger.feign.trace-id-header 必须是长度不超过 64 的跟踪头名");
        }
    }
}
