package io.stronger.log.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.logging.LogFile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

import java.util.Map;

/**
 * 在 Spring Boot 初始化日志系统前提供默认文件名，保留应用已有的日志配置。
 */
public class LogFileEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getProperty("stronger.log.enabled", Boolean.class, true)
                || !ClassUtils.isPresent("jakarta.servlet.http.HttpServletRequest", application.getClassLoader())
                || environment.containsProperty("logging.config")
                || environment.containsProperty(LogFile.FILE_NAME_PROPERTY)
                || environment.containsProperty(LogFile.FILE_PATH_PROPERTY)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource("strongerLogDefaults",
                Map.of(LogFile.FILE_NAME_PROPERTY, "logs/${spring.application.name:stronger}.log")));
    }
}
