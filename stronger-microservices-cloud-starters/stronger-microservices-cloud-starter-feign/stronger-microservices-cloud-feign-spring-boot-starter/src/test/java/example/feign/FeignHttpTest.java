package example.feign;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import feign.Request;
import feign.Retryer;
import io.stronger.common.WrapperResponse;
import io.stronger.context.StrongerContext;
import io.stronger.context.StrongerContextHolder;
import io.stronger.feign.RemoteCallException;
import io.stronger.feign.StrongerCallCapability;
import io.stronger.feign.autoconfigure.StrongerFeignAutoConfiguration;
import io.stronger.feign.autoconfigure.StrongerFeignClientConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.stronger.feign.RemoteCallException.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 在回环地址验证实际 HTTP 错误、写入次数与并发作用域
 *
 * <p>类型：class；源文件：FeignHttpTest.java</p>
 * <p>创建时间：2026/12/30 15:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class FeignHttpTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(StrongerCallCapability.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();
    private final AtomicInteger writes = new AtomicInteger();
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch pair = new CountDownLatch(2);
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private HttpServer server;
    private String url;

    /**
     * 固定回环地址上的测试接口
     *
     * <p>类型：interface；源文件：FeignHttpTest.java</p>
     * <p>创建时间：2026/12/30 15:03</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "httpTest", url = "${test.url}", configuration = StrongerFeignClientConfiguration.class)
    interface Probe {
        @GetMapping("/result/{mode}")
        Optional<Integer> result(@PathVariable("mode") final String mode);

        @GetMapping("/result/{mode}")
        void ping(@PathVariable("mode") final String mode);

        @GetMapping("/result/{mode}")
        Integer count(@PathVariable("mode") final String mode);

        @GetMapping("/result/{mode}")
        WrapperResponse<List<Integer>> wrapped(@PathVariable("mode") final String mode);

        @GetMapping("/result/list")
        List<List<Integer>> nested();

        @PostMapping("/trace/echo")
        String echo(@RequestParam("q") final String query, @RequestHeader("x-request-id") final String existing,
                    @RequestBody final String body);

        @GetMapping("/trace/{group}")
        String trace(@PathVariable("group") final String group);

        @PostMapping("/write")
        void write(@RequestParam("q") final String query, @RequestHeader("X-Test") final String header,
                   @RequestBody final String body);
    }

    /**
     * 禁用 Feign 重试及重定向，限制测试等待时间
     *
     * <p>类型：class；源文件：FeignHttpTest.java</p>
     * <p>创建时间：2026/12/30 15:03</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @EnableFeignClients(clients = Probe.class)
    static class Config {
        @Bean
        Request.Options options() {
            return new Request.Options(2, TimeUnit.SECONDS, 1, TimeUnit.SECONDS, false);
        }

        @Bean
        Retryer retryer() {
            return Retryer.NEVER_RETRY;
        }
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(workers);
        server.createContext("/", this::handle);
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort();
        events.start();
        logger.addAppender(events);
    }

    @AfterEach
    void close() {
        release.countDown();
        server.stop(0);
        workers.close();
        logger.detachAppender(events);
        events.stop();
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner().withPropertyValues("test.url=" + url)
                .withConfiguration(AutoConfigurations.of(FeignAutoConfiguration.class,
                        JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
                        StrongerFeignAutoConfiguration.class))
                .withUserConfiguration(Config.class);
    }

    private void handle(final HttpExchange exchange) throws IOException {
        try (exchange) {
            final String path = exchange.getRequestURI().getPath();
            final var ids = exchange.getRequestHeaders().get("X-Trace-Id");
            final String trace = ids == null ? "unbound" : String.join(",", ids);
            if (path.equals("/write")) {
                exchange.getRequestBody().readAllBytes();
                writes.incrementAndGet();
                release.await(5, TimeUnit.SECONDS);
                return;
            }
            if (path.equals("/trace/pair")) {
                pair.countDown();
                pair.await(3, TimeUnit.SECONDS);
            }
            final int status = switch (path) {
                case "/result/reject" -> 401;
                case "/result/absent" -> 404;
                case "/result/unavailable" -> 503;
                case "/result/none" -> 204;
                default -> 200;
            };
            final String body = switch (path) {
                case "/result/ok", "/result/slow" -> "42";
                case "/result/empty" -> "";
                case "/result/list" -> "[[42]]";
                case "/result/wrapped" -> "{\"code\":\"0\",\"data\":[42]}";
                case "/result/null" -> "{\"code\":\"0\",\"message\":\"库存查询完成\",\"data\":null}";
                case "/result/ok-code" -> "{\"code\":\"OK\",\"message\":\"SUCCESS\",\"data\":[42]}";
                case "/result/no-code" -> "{\"data\":[42]}";
                case "/result/wrong" -> "{\"code\":\"0\",\"data\":42}";
                case "/result/business" -> "{\"code\":\"OUT_OF_STOCK\",\"message\":\"demo-sensitive\"}";
                case "/trace/echo" -> exchange.getRequestURI() + " " + trace + " "
                        + exchange.getRequestHeaders().get("X-Request-Id") + " "
                        + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                default -> path.startsWith("/trace/") ? trace : "demo-sensitive";
            };
            final byte[] data = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", path.startsWith("/trace/") ? "text/plain" : "application/json");
            exchange.sendResponseHeaders(status, status == 204 ? -1 : data.length);
            if (path.equals("/result/slow")) {
                // 先发送部分正文，确保客户端已收到响应，再让剩余字节超时。
                exchange.getResponseBody().write(data[0]);
                exchange.getResponseBody().flush();
                release.await(5, TimeUnit.SECONDS);
            } else if (status != 204) {
                exchange.getResponseBody().write(data);
            }
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void keepsTheActualRequestIntactExceptForTheBoundHeader() {
        runner().withPropertyValues("stronger.feign.trace-id-header=X-Request-Id").run(ctx -> {
            final Probe api = ctx.getBean(Probe.class);
            try (final var ignored = MDC.putCloseable("traceId", "host")) {
                assertEquals("/trace/echo?q=demo-query unbound [existing] demo-body",
                        api.echo("demo-query", "existing", "demo-body"));
                assertEquals("/trace/echo?q=demo-query unbound [order-42] demo-body",
                        StrongerContextHolder.callWith(new StrongerContext("order-42"),
                                () -> api.echo("demo-query", "existing", "demo-body")));
            }
            assertEquals(2, events.list.size());
            events.list.forEach(event -> assertFalse(event.getFormattedMessage().contains("demo-")));
        });
    }

    @Test
    void distinguishesEmptyBodiesFromMalformedOrRejectedWrappers() {
        runner().run(ctx -> {
            final Probe api = ctx.getBean(Probe.class);
            assertEquals(42, api.wrapped("wrapped").data().getFirst());
            final var emptyData = api.wrapped("null");
            assertEquals("0", emptyData.code());
            assertEquals("库存查询完成", emptyData.message());
            assertNull(emptyData.data());
            assertEquals(42, api.nested().getFirst().getFirst());
            for (final String mode : List.of("none", "empty")) {
                api.ping(mode);
                assertTrue(api.result(mode).isEmpty());
                assertEquals(EMPTY, assertThrows(RemoteCallException.class, () -> api.count(mode)).getKind());
                assertEquals(EMPTY, assertThrows(RemoteCallException.class, () -> api.wrapped(mode)).getKind());
            }
            for (final String mode : List.of("bad", "no-code", "wrong")) {
                assertEquals(DECODE, assertThrows(RemoteCallException.class, () -> api.wrapped(mode)).getKind());
            }
            final var okCode = assertThrows(RemoteCallException.class, () -> api.wrapped("ok-code"));
            assertEquals(BUSINESS, okCode.getKind());
            assertEquals("OK", okCode.getBusinessCode());
            final var rejection = assertThrows(RemoteCallException.class, () -> api.wrapped("business"));
            assertEquals(BUSINESS, rejection.getKind());
            assertEquals(200, rejection.getStatus());
            assertEquals("OUT_OF_STOCK", rejection.getBusinessCode());
            assertFalse(rejection.getMessage().contains("demo-sensitive"));
            assertEquals(16, events.list.size());
            assertTrue(events.list.getLast().getFormattedMessage().endsWith(" businessCode=OUT_OF_STOCK"));
            events.list.forEach(event -> assertFalse(event.getFormattedMessage().contains("demo-sensitive")));
        });
    }

    @Test
    void mapsRealResponsesAndNeverResendsAnUncertainWrite() {
        runner().run(ctx -> {
            final Probe api = ctx.getBean(Probe.class);
            assertEquals(Optional.of(42), api.result("ok"));
            for (final String mode : List.of("reject", "absent", "unavailable", "bad", "slow")) {
                final var ex = assertThrows(RemoteCallException.class, () -> api.result(mode));
                assertEquals(switch (mode) {
                    case "bad" -> DECODE;
                    case "slow" -> TIMEOUT;
                    default -> HTTP;
                }, ex.getKind(), mode);
                assertEquals(switch (mode) {
                    case "reject" -> 401;
                    case "absent" -> 404;
                    case "unavailable" -> 503;
                    default -> 200;
                }, ex.getStatus());
                assertFalse(ex.getMessage().contains("demo-sensitive"));
            }
            final var timedOut = assertThrows(RemoteCallException.class,
                    () -> api.write("demo-query", "demo-header", "demo-body"));
            assertEquals(TIMEOUT, timedOut.getKind());
            assertNull(timedOut.getStatus());
            assertFalse(timedOut.getMessage().contains("demo-"));
            assertEquals(1, writes.get());
            release.countDown();
            server.stop(0);
            assertEquals(TRANSPORT, assertThrows(RemoteCallException.class, () -> api.result("ok")).getKind());
            assertEquals(8, events.list.size());
            events.list.forEach(event -> {
                assertFalse(event.getFormattedMessage().contains("demo-"));
                assertFalse(event.getFormattedMessage().contains(url));
                assertNull(event.getThrowableProxy());
            });
        });
    }

    @Test
    void restoresCallerAfterFailuresAndSeparatesConcurrentRequests() {
        runner().run(ctx -> {
            final Probe api = ctx.getBean(Probe.class);
            try (final var ignored = MDC.putCloseable("traceId", "host")) {
                StrongerContextHolder.callWith(new StrongerContext("outer"), () -> {
                    assertEquals("outer", api.trace("once"));
                    assertThrows(RemoteCallException.class, () -> StrongerContextHolder.callWith(
                            new StrongerContext("inner"), () -> api.result("bad")));
                    assertEquals("outer", MDC.get("traceId"));
                    assertEquals("outer", StrongerContextHolder.getTraceId());
                    return null;
                });
                assertEquals("host", MDC.get("traceId"));
                assertEquals("unbound", api.trace("once"));
            }
            try (final var pool = Executors.newFixedThreadPool(2)) {
                final List<Future<String>> calls = pool.invokeAll(List.of(
                        () -> scopedTrace(api, "first"), () -> scopedTrace(api, "second")));
                assertEquals("first", calls.getFirst().get());
                assertEquals("second", calls.getLast().get());
            }
            assertEquals(0, pair.getCount());
            assertEquals(5, events.list.size());
            assertEquals(1, events.list.stream().filter(e -> e.getFormattedMessage().contains("outcome=DECODE")).count());
        });
    }

    private static String scopedTrace(final Probe api, final String traceId) {
        final String seen = StrongerContextHolder.callWith(new StrongerContext(traceId), () -> api.trace("pair"));
        assertNull(StrongerContextHolder.getTraceId());
        assertNull(MDC.get("traceId"));
        return seen;
    }
}
