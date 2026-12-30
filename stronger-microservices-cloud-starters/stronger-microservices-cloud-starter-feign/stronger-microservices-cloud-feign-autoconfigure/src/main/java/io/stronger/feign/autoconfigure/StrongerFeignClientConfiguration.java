package io.stronger.feign.autoconfigure;

import feign.Capability;
import feign.RequestInterceptor;
import io.stronger.feign.RemoteFailureMapper;
import io.stronger.feign.StrongerCallCapability;
import io.stronger.feign.StrongerTraceInterceptor;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * 由目标 Feign 接口显式导入，在业务配置之后提供客户端默认实现
 *
 * <p>类型：class；源文件：StrongerFeignClientConfiguration.java</p>
 * <p>创建时间：2026/12/30 14:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@ImportAutoConfiguration(StrongerFeignClientConfiguration.Defaults.class)
public class StrongerFeignClientConfiguration {
    private static final String CLIENT_NAME = "spring.cloud.openfeign.client.name";

    /**
     * 仅在选中的客户端子容器内按名称和类型退让
     *
     * <p>类型：class；源文件：StrongerFeignClientConfiguration.java</p>
     * <p>创建时间：2026/12/30 14:58</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @ConditionalOnBean(StrongerFeignProperties.class)
    @ConditionalOnProperty(name = CLIENT_NAME)
    @ConditionalOnProperty(prefix = "stronger.feign", name = "enabled", matchIfMissing = true)
    static class Defaults {
        @Bean
        @ConditionalOnMissingBean(name = "strongerTraceInterceptor")
        @ConditionalOnProperty(prefix = "stronger.feign", name = "trace-enabled", matchIfMissing = true)
        RequestInterceptor strongerTraceInterceptor(final StrongerFeignProperties properties) {
            return new StrongerTraceInterceptor(properties.traceIdHeader());
        }

        @Bean
        @ConditionalOnMissingBean(RemoteFailureMapper.class)
        RemoteFailureMapper strongerRemoteFailureMapper() {
            return failure -> failure;
        }

        @Bean
        @ConditionalOnMissingBean(name = "strongerCallCapability")
        Capability strongerCallCapability(final Environment environment, final StrongerFeignProperties properties,
                                          final RemoteFailureMapper mapper) {
            return new StrongerCallCapability(environment.getRequiredProperty(CLIENT_NAME),
                    properties.summaryEnabled(), mapper);
        }
    }
}
