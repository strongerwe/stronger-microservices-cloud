package io.stronger.context.autoconfigure;

import io.stronger.context.TraceIdGenerator;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

/**
 * 在 Servlet 应用中按需注册同步请求上下文
 *
 * <p>类型：class；源文件：StrongerContextAutoConfiguration.java</p>
 * <p>创建时间：2026/12/30 12:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@AutoConfiguration
@ConditionalOnClass(name = "jakarta.servlet.Filter")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "stronger.context", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(StrongerContextProperties.class)
public class StrongerContextAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TraceIdGenerator strongerTraceIdGenerator() {
        return TraceIdGenerator::randomTraceId;
    }

    @Bean
    @ConditionalOnMissingBean
    public TraceIdResolver strongerTraceIdResolver() {
        return candidate -> candidate;
    }

    @Bean
    @ConditionalOnMissingBean(value = StrongerContextFilter.class, name = "strongerContextFilterRegistration")
    public FilterRegistrationBean<StrongerContextFilter> strongerContextFilterRegistration(
            final StrongerContextProperties properties, final TraceIdGenerator generator, final TraceIdResolver resolver) {
        final var registration = new FilterRegistrationBean<>(new StrongerContextFilter(properties, generator, resolver));
        registration.addUrlPatterns("/*");
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        registration.setAsyncSupported(true);
        registration.setOrder(0);
        return registration;
    }
}
