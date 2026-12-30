package io.stronger.context.integration;

import io.stronger.context.StrongerContextHolder;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.aspect.LogAspect;
import io.stronger.log.event.OperationLogEvent;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 通过真实 Servlet 请求验证请求上下文、宿主边界和日志联动
 *
 * <p>类型：class；源文件：ContextHttpTest.java</p>
 * <p>创建时间：2026/12/30 12:19</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class ContextHttpTest {

    private static final String HEADER = "X-Trace-Id";
    private static final String REQUEST_ID = "X-Request-Id";
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    @TempDir
    Path directory;
    private URI base;

    @AfterEach
    void closeClient() {
        client.close();
    }

    private ServletWebServerApplicationContext start(final String... properties) {
        final var args = new ArrayList<>(List.of("--server.address=127.0.0.1", "--server.port=0",
                "--server.tomcat.threads.max=1", "--server.tomcat.threads.min-spare=1",
                "--spring.main.banner-mode=off", "--logging.file.name=" + directory.resolve("orders.log")));
        args.addAll(List.of(properties));
        final var context = (ServletWebServerApplicationContext) SpringApplication.run(
                TestApplication.class, args.toArray(String[]::new));
        base = URI.create("http://127.0.0.1:" + context.getWebServer().getPort());
        return context;
    }

    private HttpResponse<String> send(final String path, final String body, final String... headers) throws Exception {
        final var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (headers.length > 0) {
            request.headers(headers);
        }
        if (body != null) {
            request.POST(HttpRequest.BodyPublishers.ofString(body));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void createsOneTracePerRequestAndReusesItOnForwardOnly() throws Exception {
        try (final var context = start()) {
            final var probe = context.getBean(HostProbe.class);
            final var first = send("/trace", null, HEADER, "client-42");
            final var second = send("/forward", null, HEADER, "client-42");
            for (final var response : List.of(first, second)) {
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).matches("[a-f0-9]{32}");
                assertThat(response.headers().allValues(HEADER)).containsExactly(response.body());
                assertThat(probe.exits.poll(5, TimeUnit.SECONDS)).isEqualTo("null|null|null|keep|added");
            }
            assertThat(first.body()).isNotEqualTo(second.body());
            assertThat(send("/async", null).body()).isEqualTo("async");
            assertThat(send("/failure", null).statusCode()).isEqualTo(409);
            assertThat(probe.dispatches).containsExactly("FORWARD|" + second.body(), "ASYNC|null", "ERROR|null");
        }
    }

    @Test
    void resolvesOnlyTrustedSingleHeadersAndRestoresHostMdc() throws Exception {
        try (final var context = start("--stronger.context.accept-incoming-trace-id=true",
                "--stronger.context.trace-id-header=" + REQUEST_ID)) {
            final var probe = context.getBean(HostProbe.class);
            final var host = send("/trace", null, "X-Test-Host", "host-7", REQUEST_ID, "upstream");
            assertThat(host.body()).isEqualTo("host-7");
            assertThat(host.headers().allValues(REQUEST_ID)).containsExactly("host-7");
            assertThat(probe.exits.poll(5, TimeUnit.SECONDS)).isEqualTo("null|null|host-7|keep|added");
            final var invalid = send("/trace", null, "X-Test-Host", "bad.value", REQUEST_ID, "upstream");
            assertThat(invalid.body()).isEqualTo("upstream");
            assertThat(probe.exits.poll(5, TimeUnit.SECONDS)).isEqualTo("null|null|bad.value|keep|added");
            for (final String value : List.of("x", "a".repeat(64))) {
                final var result = send("/trace", null, REQUEST_ID, value);
                assertThat(result.headers().allValues(REQUEST_ID)).containsExactly(value);
                assertThat(result.body()).isEqualTo(value);
                assertThat(result.headers().allValues(HEADER)).isEmpty();
            }
            for (final String[] headers : new String[][]{{HEADER, "ignored"}, {REQUEST_ID, "a", REQUEST_ID, "a"},
                    {REQUEST_ID, "a", REQUEST_ID, "b"}, {REQUEST_ID, "a,b"}, {REQUEST_ID, "a".repeat(65)},
                    {REQUEST_ID, "secret-invalid.value"}}) {
                final var rejected = send("/trace", null, headers);
                assertThat(rejected.body()).matches("[a-f0-9]{32}");
                assertThat(rejected.headers().allValues(REQUEST_ID)).containsExactly(rejected.body());
            }
        }
        assertThat(Files.readString(directory.resolve("orders.log"))).doesNotContain("secret-invalid");
    }

    @Test
    void preservesBusinessInputAndHostRejectionWithOrWithoutContext() throws Exception {
        final String json = "{\"id\":\"body\",\"traceId\":\"secret-body\"}";
        for (final boolean enabled : List.of(true, false)) {
            try (final var context = start("--stronger.context.enabled=" + enabled)) {
                final var result = send("/echo?id=query&traceId=secret-query", json, "Content-Type", "application/json");
                assertThat(result.body()).isEqualTo("query|secret-query|" + json);
                assertThat(send("/echo", "").body()).isEqualTo("null|null|");
                assertThat(send("/echo", "plain").body()).isEqualTo("null|null|plain");
                final var rejection = send("/reject", null);
                assertThat(rejection.statusCode()).isEqualTo(409);
                assertThat(rejection.body()).isEqualTo("order rejected");
                assertThat(context.containsBean("strongerContextFilterRegistration")).isEqualTo(enabled);
                if (enabled) {
                    assertThat(result.headers().firstValue(HEADER).orElseThrow()).matches("[a-f0-9]{32}");
                } else {
                    assertThat(result.headers().allValues(HEADER)).isEmpty();
                }
            }
        }
        assertThat(Files.readString(directory.resolve("orders.log"))).doesNotContain("secret-");
    }

    @Test
    void correlatesTwoProxiedMethodsInFileAndEventsWithoutLeakingExcludedFields() throws Exception {
        try (final var context = start()) {
            final var result = send("/orders", "{\"id\":\"42\",\"token\":\"secret-token\"}",
                    "Content-Type", "application/json");
            final String trace = result.headers().firstValue(HEADER).orElseThrow();
            assertThat(result.body()).isEqualTo(trace + "|" + trace);
            final var events = context.getBean(OrderAspect.class).events;
            assertThat(events).hasSize(2);
            assertThat(events.getFirst().method()).endsWith("OrderService.accept()");
            assertThat(events.getLast().method()).endsWith("OrderController.submit()");
            final String file = Files.readString(directory.resolve("orders.log"));
            assertThat(file).doesNotContain("secret-token");
            for (final var event : events) {
                assertThat(event.traceId()).isEqualTo(trace);
                assertThat(event.requestData()).contains("42").doesNotContain("secret-token");
                assertThat(event.responseData()).contains(trace);
                assertThat(event.durationMillis()).isNotNegative();
                final String method = event.method().substring(event.method().lastIndexOf('$') + 1).replace("()", "");
                final String prefix = method + "|" + event.title() + "[" + trace + "]";
                final var lines = file.lines().filter(line -> line.contains(prefix)).toList();
                assertThat(lines).hasSize(2);
                assertThat(lines.getFirst()).contains("请求入参", "42");
                assertThat(lines.getLast()).contains("响应结果[" + event.durationMillis() + "ms]");
            }
        }
    }

    /**
     * 提供仅用于集成测试的 Servlet 应用与宿主过滤器
     *
     * <p>类型：class；源文件：ContextHttpTest.java</p>
     * <p>创建时间：2026/12/30 12:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({OrderController.class, OrderService.class, OrderAspect.class, HostProbe.class})
    static class TestApplication {

        @Bean
        FilterRegistrationBean<Filter> host(final HostProbe probe) {
            final var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                final String before = MDC.get("traceId");
                final String host = ((HttpServletRequest) request).getHeader("X-Test-Host");
                if (host != null) {
                    MDC.put("traceId", host);
                }
                MDC.put("tag", "keep");
                try {
                    chain.doFilter(request, response);
                } finally {
                    probe.exits.add(before + "|" + StrongerContextHolder.getTraceId() + "|" + MDC.get("traceId")
                            + "|" + MDC.get("tag") + "|" + MDC.get("other"));
                    MDC.clear();
                }
            });
            registration.setName("testHost");
            registration.setOrder(-1);
            registration.setDispatcherTypes(DispatcherType.REQUEST);
            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> dispatch(final HostProbe probe) {
            final var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                probe.dispatches.add(request.getDispatcherType() + "|" + StrongerContextHolder.getTraceId());
                chain.doFilter(request, response);
            });
            registration.setName("testDispatch");
            registration.setDispatcherTypes(DispatcherType.ASYNC, DispatcherType.ERROR, DispatcherType.FORWARD);
            registration.setOrder(1);
            return registration;
        }
    }

    /**
     * 记录请求进入和离开过滤链时的线程状态及再次派发情况
     *
     * <p>类型：class；源文件：ContextHttpTest.java</p>
     * <p>创建时间：2026/12/30 12:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class HostProbe {
        final LinkedBlockingQueue<String> exits = new LinkedBlockingQueue<>();
        final List<String> dispatches = new CopyOnWriteArrayList<>();
    }

    /**
     * 替代远程持久化并收集操作日志事件
     *
     * <p>类型：class；源文件：ContextHttpTest.java</p>
     * <p>创建时间：2026/12/30 12:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Aspect
    static class OrderAspect extends LogAspect {
        final List<OperationLogEvent> events = new CopyOnWriteArrayList<>();

        @Override
        protected void saveOperLog(final OperationLogEvent event) {
            events.add(event);
        }
    }

    /**
     * 验证另一个代理 Bean 中的业务查询与字段排除
     *
     * <p>类型：class；源文件：ContextHttpTest.java</p>
     * <p>创建时间：2026/12/30 12:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class OrderService {
        @AopLog(title = "受理订单", excludeParamNames = "token")
        public String accept(final Map<String, String> order) {
            return StrongerContextHolder.getTraceId();
        }
    }

    /**
     * 暴露同步、异常、转发和异步派发测试接口
     *
     * <p>类型：class；源文件：ContextHttpTest.java</p>
     * <p>创建时间：2026/12/30 12:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @RestController
    static class OrderController {
        private final OrderService service;

        OrderController(final OrderService service) {
            this.service = service;
        }

        @AopLog(title = "提交订单", excludeParamNames = "token")
        @PostMapping("/orders")
        public String submit(@RequestBody final Map<String, String> order) {
            return StrongerContextHolder.getTraceId() + "|" + service.accept(order);
        }

        @GetMapping("/trace")
        public String trace() {
            MDC.put("other", "added");
            final String current = StrongerContextHolder.getTraceId();
            return current != null && current.equals(MDC.get("traceId")) ? current : "mismatch";
        }

        @GetMapping("/forward")
        public void forward(final HttpServletRequest request, final HttpServletResponse response)
                throws ServletException, IOException {
            request.getRequestDispatcher("/trace").forward(request, response);
        }

        @GetMapping("/async")
        public Callable<String> async() {
            return () -> "async";
        }

        @GetMapping("/failure")
        public void failure(final HttpServletResponse response) throws IOException {
            response.sendError(409);
        }

        @PostMapping("/echo")
        public String echo(final HttpServletRequest request) throws IOException {
            return request.getParameter("id") + "|" + request.getParameter("traceId") + "|"
                    + new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }

        @GetMapping("/reject")
        public String reject() {
            throw new IllegalStateException("secret-rejection");
        }

        @ExceptionHandler(IllegalStateException.class)
        public ResponseEntity<String> handleRejection() {
            return ResponseEntity.status(409).body("order rejected");
        }
    }
}
