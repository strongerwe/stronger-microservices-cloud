package io.stronger.log.config;

import io.stronger.log.aspect.LogAspect;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 操作日志的自动装配开关与单次输出长度配置
 *
 * <p>类型：record；源文件：LogProperties.java</p>
 * <p>创建时间：2026/12/30 09:52</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@ConfigurationProperties("stronger.log")
public record LogProperties(
        /* 是否启用默认日志切面及默认日志文件名。 */
        @DefaultValue("true") boolean enabled,
        /* 单次日志正文的最大字符数，超出后附加截断提示。 */
        @DefaultValue("" + LogAspect.DEFAULT_MAX_LENGTH) int maxLength) {
}
