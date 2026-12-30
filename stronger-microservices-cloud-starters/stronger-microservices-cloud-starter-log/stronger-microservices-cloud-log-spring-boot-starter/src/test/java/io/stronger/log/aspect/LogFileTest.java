package io.stronger.log.aspect;

import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.config.LogProperties;
import io.stronger.log.event.OperationLogEvent;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证日志组件的文件输出及自动装配
 *
 * <p>类型：class；源文件：LogFileTest.java</p>
 * <p>创建时间：2026/12/26 23:31</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/26
 */
class LogFileTest {

    @Test
    void enablesFileLoggingByDefault() throws Exception {
        String name = "log-test-" + UUID.randomUUID();
        Path file = Path.of("logs", name + ".log");
        try (var context = application().run("--spring.application.name=" + name)) {
            context.getBean(Controller.class).update(new HashMap<>());
            assertTrue(Files.isRegularFile(file));
            assertTrue(Files.readString(file).contains("响应结果"));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private SpringApplication application() {
        SpringApplication app = new SpringApplication(TestApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setBannerMode(Banner.Mode.OFF);
        return app;
    }

    @Test
    void customAspectKeepsTraceAndNeverPrintsDiagnosticSecrets(@TempDir final Path directory) throws Exception {
        final var file = directory.resolve("diagnostics.log");
        final SpringApplication app = application();
        app.addPrimarySources(List.of(OrderAspect.class));
        try (var context = app.run("--logging.file.name=" + file, "--logging.level.io.stronger.log=DEBUG")) {
            final var controller = context.getBean(Controller.class);
            final var aspect = context.getBean(OrderAspect.class);
            assertEquals(Map.of("orderAspect", aspect), context.getBeansOfType(LogAspect.class));
            final var payload = new BrokenPayload();
            assertSame(payload, controller.echo(payload));
            final var generated = aspect.events.getFirst().traceId();
            assertNull(MDC.get("traceId"));
            try (var trace = MDC.putCloseable("traceId", "flow-1")) {
                assertThrows(IllegalStateException.class, controller::fail);
                assertEquals("flow-1", MDC.get("traceId"));
            }
            assertEquals(2, aspect.events.size());
            assertEquals("flow-1", aspect.events.getLast().traceId());
            final String output = Files.readString(file);
            assertTrue(output.contains("[" + generated + "]请求入参"));
            assertTrue(output.contains("[" + generated + "]响应结果"));
            assertEquals(2, output.lines().filter(line -> line.contains("跳过不可序列化的值")).count());
            assertEquals(2, output.lines().filter(line -> line.contains("记录操作日志失败")).count());
            assertFalse(output.contains("private-"));
            assertFalse(output.contains("执行失败"));
            assertFalse(output.contains("at io.stronger.log."));
        }
    }

    @Test
    void keepsFileConfigurationWhenAopIsDisabled(@TempDir final Path directory) throws Exception {
        final var file = directory.resolve("host.log");
        try (var context = application().run("--logging.file.name=" + file, "--spring.aop.auto=false",
                "--stronger.log.max-length=36")) {
            assertEquals(36, context.getBean(LogProperties.class).maxLength());
            context.getBean(Controller.class).update(new HashMap<>());
            assertFalse(Files.readString(file).contains("Controller.update"));
        }
    }

    @Test
    void honorsConfiguredFileDirectoryAndLimitsLongMessages(@TempDir final Path directory) throws Exception {
        try (var context = application().run("--logging.file.path=" + directory, "--stronger.log.max-length=18",
                "--logging.pattern.file=%level %msg%n")) {
            var input = new HashMap<>(Map.of("name", "1234567890abcdef", "note", "a".repeat(100)));
            context.getBean(Controller.class).update(input);
            String output = Files.readString(directory.resolve("spring.log"));
            assertEquals(2, output.lines().filter(line -> line.contains("...(truncated, total=")).count());
            assertFalse(output.contains("a".repeat(100)));
        }
    }

    @Test
    void remainsInactiveWhenDisabled() {
        try (var context = application().run("--stronger.log.enabled=false")) {
            assertTrue(context.getBeansOfType(LogAspect.class).isEmpty());
            assertNull(context.getEnvironment().getProperty("logging.file.name"));
        }
    }

    @Test
    void writesFilteredRequestBeforeInvocationAndCorrelatesResponseAndFailures(@TempDir final Path directory) throws Exception {
        Path file = directory.resolve("application.log");
        try (var context = application().run("--logging.file.name=" + file, "--logging.pattern.file=%level %msg%n")) {
            Controller controller = context.getBean(Controller.class);
            Map<String, String> input = new HashMap<>(Map.of("name", "before", "password", "secret", "token", "secret"));
            controller.update(input);
            String output = Files.readString(file);
            var request = Pattern.compile("INFO Controller.update\\|修改\\[([^]]+)]请求入参:\\{\"name\":\"before\"}").matcher(output);
            assertTrue(request.find(), output);
            String prefix = "INFO Controller.update|修改[" + request.group(1) + "]响应结果";
            assertTrue(output.substring(request.end()).matches("(?s).*" + Pattern.quote(prefix)
                    + "\\[\\d+ms]:\\{\"name\":\"after\"}.*"), output);
            assertFalse(output.contains("secret"));

            try (var trace = MDC.putCloseable("traceId", "test-trace")) {
                assertThrows(BizRuntimeException.class, controller::reject);
                assertThrows(BizException.class, controller::invalid);
                assertThrows(IllegalStateException.class, controller::fail);
                controller.hidden("private-data");
            }
            output = Files.readString(file);
            assertTrue(output.contains("WARN Controller.reject|拒绝[test-trace]自定义业务异常"));
            assertTrue(output.contains("\"code\":\"403\""));
            assertTrue(output.contains("WARN Controller.invalid|校验[test-trace]自定义业务异常"));
            assertTrue(output.contains("ERROR Controller.fail|失败[test-trace]出现异常"));
            assertFalse(output.contains("执行失败"));
            assertFalse(output.contains("禁止操作"));
            assertFalse(output.contains("校验失败"));
            assertFalse(output.contains("private-data"));
        }
    }

    /**
     * 模拟业务替换切面并在保存回调中抛出异常
     *
     * <p>类型：class；源文件：LogFileTest.java</p>
     * <p>创建时间：2026/12/30 09:56</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Aspect
    @Component("orderAspect")
    static class OrderAspect extends LogAspect {
        final List<OperationLogEvent> events = new ArrayList<>();

        @Override
        protected void saveOperLog(final OperationLogEvent event) {
            events.add(event);
            throw new IllegalStateException("private-callback");
        }
    }

    /**
     * 模拟序列化期间读取属性失败的请求与响应
     *
     * <p>类型：class；源文件：LogFileTest.java</p>
     * <p>创建时间：2026/12/30 09:56</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public static class BrokenPayload {
        public String getData() {
            throw new IllegalStateException("private-getter");
        }
    }

    /**
     * 提供独立日志测试应用配置
     *
     * <p>类型：class；源文件：LogFileTest.java</p>
     * <p>创建时间：2026/12/26 23:31</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class TestApplication {
        @Bean
        Controller controller() {
            return new Controller();
        }
    }

    /**
     * 提供文件日志验证所需的业务方法
     *
     * <p>类型：class；源文件：LogFileTest.java</p>
     * <p>创建时间：2026/12/26 23:31</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    static class Controller {
        @AopLog
        public Object echo(final Object input) {
            return input;
        }

        @AopLog(title = "修改", excludeParamNames = "token")
        public Map<String, String> update(final Map<String, String> input) {
            input.put("name", "after");
            return input;
        }

        @AopLog(title = "拒绝")
        public void reject() {
            throw new BizRuntimeException("403", "禁止操作");
        }

        @AopLog(title = "校验")
        public void invalid() throws BizException {
            throw new BizException("400", "校验失败");
        }

        @AopLog(title = "失败")
        public void fail() {
            throw new IllegalStateException("执行失败");
        }

        @AopLog(isSaveRequestData = false, isSaveResponseData = false)
        public String hidden(final String value) {
            return value;
        }
    }
}
