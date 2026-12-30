package io.stronger.context.autoconfigure;

import io.stronger.context.StrongerContextHolder;
import io.stronger.context.TraceIdGenerator;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 Servlet 条件装配、属性约束和宿主替换规则
 *
 * <p>类型：class；源文件：StrongerContextAutoConfigurationTest.java</p>
 * <p>创建时间：2026/12/30 12:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class StrongerContextAutoConfigurationTest {

    private static final String REGISTRATION = "strongerContextFilterRegistration";
    private static final AutoConfigurations CONFIG = AutoConfigurations.of(StrongerContextAutoConfiguration.class);
    private final WebApplicationContextRunner web = new WebApplicationContextRunner().withConfiguration(CONFIG);

    @Test
    void registersExactlyOneRequestFilterAlongsideUnrelatedFilter() {
        web.withBean("unrelated", Filter.class, () -> (request, response, chain) -> chain.doFilter(request, response))
                .run(context -> {
                    assertThat(context).hasSingleBean(TraceIdGenerator.class).hasSingleBean(TraceIdResolver.class)
                            .hasSingleBean(FilterRegistrationBean.class).doesNotHaveBean(StrongerContextFilter.class)
                            .hasBean("strongerTraceIdGenerator").hasBean("strongerTraceIdResolver").hasBean("unrelated");
                    assertThat(context.getBean(StrongerContextProperties.class))
                            .isEqualTo(new StrongerContextProperties(true, "X-Trace-Id", false, true));
                    final var registration = context.getBean(REGISTRATION, FilterRegistrationBean.class);
                    assertThat(registration.getFilter()).isInstanceOf(StrongerContextFilter.class);
                    assertThat(registration.getOrder()).isZero();
                    assertThat(registration.getUrlPatterns()).containsExactly("/*");
                    assertThat(registration.determineDispatcherTypes()).containsExactly(DispatcherType.REQUEST);
                    assertThat(registration.isAsyncSupported()).isTrue();
                });
    }

    @Test
    void bindsConfiguredNamesAndSwitchesAndRejectsUnsafeNamesAtStartup() {
        final String name = "x-" + "a".repeat(53) + "-tRace-Id";
        assertThat(name).hasSize(64);
        web.withPropertyValues("stronger.context.trace-id-header=" + name,
                        "stronger.context.accept-incoming-trace-id=true", "stronger.context.write-response-header=false")
                .run(context -> assertThat(context.getBean(StrongerContextProperties.class))
                        .isEqualTo(new StrongerContextProperties(true, name, true, false)));
        for (final String invalid : new String[]{"Authorization", "X--Trace-Id", "X-Trace-Id!", "X-a.b-Request-Id",
                name.replace("x-", "x-b"), "X-Request", "X-Trace-Id,secret", ""}) {
            web.withPropertyValues("stronger.context.trace-id-header=" + invalid)
                    .run(context -> assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                            .hasStackTraceContaining("stronger.context.trace-id-header"));
        }
    }

    @Test
    void noDefaultsWhenDisabledOutsideWebOrWithoutServletClasses() {
        web.withPropertyValues("stronger.context.enabled=false", "stronger.context.trace-id-header=Authorization")
                .run(this::assertAbsent);
        new ApplicationContextRunner().withConfiguration(CONFIG).run(this::assertAbsent);
        web.withClassLoader(new FilteredClassLoader(Filter.class)).run(this::assertAbsent);
        new ApplicationContextRunner().withConfiguration(CONFIG)
                .withClassLoader(new FilteredClassLoader("jakarta.servlet")).run(this::assertAbsent);
    }

    private void assertAbsent(final ApplicationContext context) {
        assertThat(context.containsBean(REGISTRATION)).isFalse();
        assertThat(context.getBeanNamesForType(TraceIdGenerator.class)).isEmpty();
        assertThat(context.getBeanNamesForType(TraceIdResolver.class)).isEmpty();
        assertThat(context.getBeanNamesForType(StrongerContextProperties.class)).isEmpty();
    }

    @Test
    void backsOffForEitherManagedFilterOrNamedRegistration() {
        final var filter = new StrongerContextFilter(new StrongerContextProperties(true, "X-Trace-Id", false, true),
                () -> "custom", candidate -> candidate);
        web.withBean("myFilter", StrongerContextFilter.class, () -> filter)
                .run(context -> assertThat(context).hasSingleBean(StrongerContextFilter.class)
                        .doesNotHaveBean(REGISTRATION));
        final var registration = new FilterRegistrationBean<>(filter);
        web.withBean(REGISTRATION, FilterRegistrationBean.class, () -> registration)
                .run(context -> {
                    assertThat(context).hasSingleBean(FilterRegistrationBean.class).doesNotHaveBean(StrongerContextFilter.class);
                    assertThat(context.getBean(REGISTRATION)).isSameAs(registration);
                });
    }

    @Test
    void usesHostCandidatesAndRespectsPrimary() {
        final var candidates = web.withPropertyValues("stronger.context.accept-incoming-trace-id=true")
                .withBean("hostGenerator", TraceIdGenerator.class, () -> () -> "generated", bean -> bean.setPrimary(true))
                .withBean("hostResolver", TraceIdResolver.class, () -> value -> "mapped", bean -> bean.setPrimary(true));
        candidates.run(context -> assertThat(context).hasSingleBean(TraceIdGenerator.class).hasSingleBean(TraceIdResolver.class)
                .doesNotHaveBean("strongerTraceIdGenerator").doesNotHaveBean("strongerTraceIdResolver"));
        candidates.withBean("otherGenerator", TraceIdGenerator.class, () -> () -> "wrong")
                .withBean("otherResolver", TraceIdResolver.class, () -> value -> "wrong")
                .run(context -> {
                    final Filter filter = context.getBean(REGISTRATION, FilterRegistrationBean.class).getFilter();
                    final var request = new MockHttpServletRequest();
                    filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                            assertThat(StrongerContextHolder.getTraceId()).isEqualTo("generated"));
                    request.addHeader("X-Trace-Id", "input");
                    filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                            assertThat(StrongerContextHolder.getTraceId()).isEqualTo("mapped"));
                });
    }

    @Test
    void ambiguousExtensionsAreReportedByType() {
        web.withBean("first", TraceIdGenerator.class, () -> () -> "a")
                .withBean("second", TraceIdGenerator.class, () -> () -> "b")
                .run(context -> assertThat(context.getStartupFailure()).hasStackTraceContaining(TraceIdGenerator.class.getName()));
        web.withBean("first", TraceIdResolver.class, () -> value -> "a")
                .withBean("second", TraceIdResolver.class, () -> value -> "b")
                .run(context -> assertThat(context.getStartupFailure()).hasStackTraceContaining(TraceIdResolver.class.getName()));
    }
}
