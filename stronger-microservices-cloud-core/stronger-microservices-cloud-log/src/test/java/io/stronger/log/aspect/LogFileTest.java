package io.stronger.log.aspect;

import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.log.annotation.AopLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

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
    void honorsConfiguredFileDirectoryAndLimitsLongMessages(@TempDir Path directory) throws Exception {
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
    void writesFilteredRequestBeforeInvocationAndCorrelatesResponseAndFailures(@TempDir Path directory) throws Exception {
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
            assertFalse(output.contains("private-data"));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class TestApplication {
        @Bean
        Controller controller() {
            return new Controller();
        }
    }

    static class Controller {
        @AopLog(title = "修改", excludeParamNames = "token")
        public Map<String, String> update(Map<String, String> input) {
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
        public String hidden(String value) {
            return value;
        }
    }
}
