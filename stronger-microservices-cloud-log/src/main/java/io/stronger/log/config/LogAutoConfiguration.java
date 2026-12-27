package io.stronger.log.config;

import io.stronger.log.aspect.LogAspect;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * 引入日志组件后自动注册切面，无需业务应用扫描组件所在的包。
 *
 * <p>类型：class；源文件：LogAutoConfiguration.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
@AutoConfiguration
@ConditionalOnClass(HttpServletRequest.class)
@ConditionalOnProperty(prefix = "stronger.log", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LogAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LogAspect logAspect(Environment environment) {
        return new LogAspect(environment.getProperty("stronger.log.max-length", Integer.class, LogAspect.DEFAULT_MAX_LENGTH));
    }
}
