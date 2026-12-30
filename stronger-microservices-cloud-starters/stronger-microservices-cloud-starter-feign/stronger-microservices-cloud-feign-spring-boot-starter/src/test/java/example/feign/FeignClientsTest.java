package example.feign;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import feign.Capability;
import feign.Client;
import feign.Request;
import feign.RequestInterceptor;
import feign.Response;
import feign.codec.Decoder;
import feign.codec.ErrorDecoder;
import io.stronger.common.WrapperResponse;
import io.stronger.context.StrongerContext;
import io.stronger.context.StrongerContextHolder;
import io.stronger.feign.RemoteCallException;
import io.stronger.feign.RemoteFailureMapper;
import io.stronger.feign.StrongerCallCapability;
import io.stronger.feign.autoconfigure.StrongerFeignAutoConfiguration;
import io.stronger.feign.autoconfigure.StrongerFeignClientConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static io.stronger.feign.RemoteCallException.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 通过真实客户端子容器和可控传输验证独立装配与响应矩阵
 *
 * <p>类型：class；源文件：FeignClientsTest.java</p>
 * <p>创建时间：2026/12/30 15:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class FeignClientsTest {
    private static final String REJECTED = "{\"code\":\"NO_STOCK\",\"message\":\"demo-sensitive\"}";
    private final Logger logger = (Logger) LoggerFactory.getLogger(StrongerCallCapability.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();
    private Request last;
    private int status = 200;
    private String body = REJECTED;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FeignAutoConfiguration.class,
                    HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class,
                    StrongerFeignAutoConfiguration.class))
            .withBean(Client.class, () -> (request, options) -> {
                last = request;
                return Response.builder().request(request).status(status)
                        .headers(Map.of("Content-Type", List.of("application/json")))
                        .body(body, StandardCharsets.UTF_8).build();
            })
            .withUserConfiguration(Clients.class);

    @BeforeEach
    void attach() {
        events.start();
        logger.addAppender(events);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(events);
        events.stop();
    }

    /**
     * 显式注册同一服务的多个客户端
     *
     * <p>类型：class；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @EnableFeignClients(clients = {Stock.class, Plain.class, Custom.class, Replaced.class, Dismiss.class})
    static class Clients {
        @Bean
        RequestInterceptor hostHeader() {
            return template -> template.header("X-Host", "kept");
        }
    }

    /**
     * 带同名业务字段的普通响应
     *
     * <p>类型：record；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    record Item(String code, String message, String data) {
    }

    /**
     * 显式启用增强的库存客户端
     *
     * <p>类型：interface；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "inventory", contextId = "stockRead", url = "http://inventory.invalid",
            configuration = StrongerFeignClientConfiguration.class)
    interface Stock {
        @GetMapping("/stocks")
        WrapperResponse<List<Item>> stocks();

        @GetMapping("/items")
        List<List<Item>> items();

        @GetMapping("/item")
        Item item();

        @GetMapping("/maybe")
        Optional<Item> maybe();

        @GetMapping("/ping")
        void ping();
    }

    /**
     * 未启用增强的同名服务客户端
     *
     * <p>类型：interface；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "inventory", contextId = "plain", url = "http://inventory.invalid")
    interface Plain {
        @GetMapping("/stocks")
        WrapperResponse<List<Item>> stocks();
    }

    /**
     * 显式保留宿主忽略 404 策略的客户端
     *
     * <p>类型：interface；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "inventory", contextId = "dismiss", url = "http://inventory.invalid",
            dismiss404 = true, configuration = StrongerFeignClientConfiguration.class)
    interface Dismiss {
        @GetMapping("/maybe")
        Optional<Item> maybe();
    }

    /**
     * 指定业务解码器及映射器的客户端
     *
     * <p>类型：interface；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "inventory", contextId = "custom", url = "http://inventory.invalid",
            configuration = {StrongerFeignClientConfiguration.class, HostConfig.class})
    interface Custom {
        @GetMapping("/stocks")
        WrapperResponse<String> stocks();
    }

    /**
     * 记录业务扩展的调用次数
     *
     * <p>类型：class；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class HostConfig {
        final AtomicInteger decoded = new AtomicInteger();
        final AtomicInteger mapped = new AtomicInteger();
        final AtomicInteger errors = new AtomicInteger();
        final IllegalStateException rejection = new IllegalStateException("host rejection");

        @Bean
        Decoder localDecoder() {
            return (response, type) -> {
                decoded.incrementAndGet();
                return new WrapperResponse<>("CUSTOM", null, null);
            };
        }

        @Bean
        ErrorDecoder localErrorDecoder() {
            return (key, response) -> {
                errors.incrementAndGet();
                return rejection;
            };
        }

        @Bean
        RemoteFailureMapper localMapper() {
            return failure -> {
                mapped.incrementAndGet();
                return new IllegalArgumentException(failure.getBusinessCode());
            };
        }
    }

    /**
     * 按名称替换默认增强的客户端
     *
     * <p>类型：interface；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @FeignClient(name = "inventory", contextId = "replaced", url = "http://inventory.invalid",
            configuration = {StrongerFeignClientConfiguration.class, Replacement.class})
    interface Replaced {
        @GetMapping("/stocks")
        WrapperResponse<String> stocks();
    }

    /**
     * 通过约定名称提供自定义组件
     *
     * <p>类型：class；源文件：FeignClientsTest.java</p>
     * <p>创建时间：2026/12/30 15:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Replacement {
        @Bean
        RequestInterceptor strongerTraceInterceptor() {
            return template -> template.header("X-Custom", "once");
        }

        @Bean
        Capability strongerCallCapability() {
            return new Capability() { };
        }
    }

    @Test
    void selectsByContextIdAndKeepsOtherInterceptors() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed().doesNotHaveBean("strongerTraceInterceptor")
                    .doesNotHaveBean("strongerCallCapability");
            final var stock = ctx.getBean(Stock.class);
            final var plain = ctx.getBean(Plain.class);
            StrongerContextHolder.callWith(new StrongerContext("orders-42"), () -> {
                final var failure = assertThrows(RemoteCallException.class, stock::stocks);
                assertEquals(BUSINESS, failure.getKind());
                assertEquals("NO_STOCK", failure.getBusinessCode());
                assertThat(last.headers().get("X-Trace-Id")).containsExactly("orders-42");
                assertThat(last.headers().get("X-Host")).containsExactly("kept");
                assertEquals("NO_STOCK", plain.stocks().code());
                assertThat(last.headers()).doesNotContainKey("X-Trace-Id").containsKey("X-Host");
                return null;
            });
            assertEquals(1, events.list.size());
            assertThat(events.list.getFirst().getFormattedMessage())
                    .contains("client=stockRead method=stocks status=200 outcome=BUSINESS", "businessCode=NO_STOCK")
                    .doesNotContain("demo-sensitive");
        });
    }

    @Test
    void keepsDeclaredTypesAndEmptyPayloadSemantics() {
        runner.run(ctx -> {
            final Stock stock = ctx.getBean(Stock.class);
            final String item = "{\"code\":\"DTO\",\"data\":\"value\"}";
            body = "{\"code\":\"0\",\"data\":[" + item + "]}";
            assertEquals("value", stock.stocks().data().getFirst().data());
            body = "[[" + item + "]]";
            assertEquals("DTO", stock.items().getFirst().getFirst().code());
            body = item;
            assertEquals("DTO", stock.item().code());
            body = "";
            for (final int value : List.of(200, 204)) {
                status = value;
                stock.ping();
                assertTrue(stock.maybe().isEmpty());
                assertEquals(EMPTY, assertThrows(RemoteCallException.class, stock::item).getKind());
                assertEquals(EMPTY, assertThrows(RemoteCallException.class, stock::stocks).getKind());
            }
            status = 200;
            for (final String invalid : List.of("{}", "{bad", "{\"code\":\"0\",\"data\":123}")) {
                body = invalid;
                assertEquals(DECODE, assertThrows(RemoteCallException.class, stock::stocks).getKind());
            }
        });
    }

    @Test
    void separatesMissingResourceFromEmptyOptional() {
        runner.run(ctx -> {
            final Stock stock = ctx.getBean(Stock.class);
            for (final int value : List.of(401, 503, 404)) {
                status = value;
                final var failure = assertThrows(RemoteCallException.class, stock::maybe);
                assertEquals(HTTP, failure.getKind());
                assertEquals(status, failure.getStatus());
                assertFalse(failure.getMessage().contains("demo-sensitive"));
            }
            assertTrue(ctx.getBean(Dismiss.class).maybe().isEmpty());
        });
    }

    @Test
    void respectsCustomDecodersAndMapperExactlyOnce() {
        runner.run(ctx -> {
            final Custom custom = ctx.getBean(Custom.class);
            final var counts = ctx.getBean(FeignClientFactory.class).getInstance("custom", HostConfig.class);
            assertEquals("CUSTOM", assertThrows(IllegalArgumentException.class, custom::stocks).getMessage());
            status = 503;
            assertSame(counts.rejection, assertThrows(IllegalStateException.class, custom::stocks));
            assertEquals(1, counts.decoded.get());
            assertEquals(1, counts.errors.get());
            assertEquals(1, counts.mapped.get());
        });
    }

    @Test
    void backsOffByBeanNameRegardlessOfConfigurationOrder() {
        runner.run(ctx -> {
            final Replaced api = ctx.getBean(Replaced.class);
            StrongerContextHolder.callWith(new StrongerContext("bound"), () -> {
                assertEquals("NO_STOCK", api.stocks().code());
                assertThat(last.headers().get("X-Custom")).containsExactly("once");
                assertThat(last.headers()).doesNotContainKey("X-Trace-Id");
                return null;
            });
            assertTrue(events.list.isEmpty());
        });
    }

    @Test
    void switchesAreIndependent() {
        for (final String key : List.of("enabled", "trace-enabled", "summary-enabled")) {
            events.list.clear();
            runner.withPropertyValues("stronger.feign." + key + "=false", "stronger.feign.trace-id-header=X-Request-Id")
                    .run(ctx -> {
                        final Stock api = ctx.getBean(Stock.class);
                        StrongerContextHolder.callWith(new StrongerContext("order-42"), () -> {
                            if (key.equals("enabled")) {
                                assertEquals("NO_STOCK", api.stocks().code());
                            } else {
                                assertEquals(BUSINESS, assertThrows(RemoteCallException.class, api::stocks).getKind());
                            }
                            assertEquals(key.equals("summary-enabled"), last.headers().containsKey("X-Request-Id"));
                            assertEquals(key.equals("trace-enabled") ? 1 : 0, events.list.size());
                            return null;
                        });
                    });
        }
    }
}
