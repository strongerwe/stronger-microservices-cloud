package io.stronger.feign.autoconfigure;

import feign.Capability;
import feign.RequestInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证属性默认值、可选依赖和父容器隔离
 *
 * <p>类型：class；源文件：StrongerFeignAutoConfigurationTest.java</p>
 * <p>创建时间：2026/12/30 14:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class StrongerFeignAutoConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(StrongerFeignAutoConfiguration.class));

    @Test
    void bindsMetadataDefaultsWithoutInstallingGlobalComponents() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(StrongerFeignProperties.class)
                    .doesNotHaveBean(RequestInterceptor.class).doesNotHaveBean(Capability.class);
            assertThat(context.getBean(StrongerFeignProperties.class))
                    .isEqualTo(new StrongerFeignProperties(true, true, true, "X-Trace-Id"));
        });
    }

    @Test
    void backsOffWhenFeignOrSpringIntegrationIsMissing() {
        for (final String missing : new String[]{"feign", "org.springframework.cloud.openfeign"}) {
            runner.withClassLoader(new FilteredClassLoader(missing)).run(context ->
                    assertThat(context).hasNotFailed().doesNotHaveBean(StrongerFeignProperties.class));
        }
    }

    @Test
    void validatesOnlyEnabledTraceHeaders() {
        final String longest = "X-" + "a".repeat(51) + "-Request-Id";
        for (final String valid : new String[]{"x-request-id", "X-Orders-Trace-Id", longest}) {
            runner.withPropertyValues("stronger.feign.trace-id-header=" + valid).run(context ->
                    assertThat(context.getBean(StrongerFeignProperties.class).traceIdHeader()).isEqualTo(valid));
        }
        for (final String invalid : new String[]{"", "Cookie", "X-Tenant", longest.replace("X-", "X-aa")}) {
            runner.withPropertyValues("stronger.feign.trace-id-header=" + invalid).run(context ->
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class));
        }
        runner.withPropertyValues("stronger.feign.trace-enabled=false", "stronger.feign.trace-id-header=ignored")
                .run(context -> assertThat(context).hasNotFailed());
        runner.withPropertyValues("stronger.feign.enabled=false", "stronger.feign.trace-id-header=ignored")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
