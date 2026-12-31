package io.stronger.dict.web;

import com.alibaba.fastjson2.support.spring6.http.converter.FastJsonHttpMessageConverter;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.stronger.common.WrapperResponse;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictLoadException;
import io.stronger.dict.DictProvider;
import io.stronger.dict.DictResolver;
import io.stronger.dict.RoutingDictProvider;
import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.DictTranslate;
import io.stronger.dict.annotation.EnumDict;
import io.stronger.dict.config.DictAutoConfiguration;
import io.stronger.dict.config.DictRegistry;
import io.stronger.dict.fixture.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 通过 MVC 请求核对字典批量次数、回填结果、跳过路径和请求隔离
 *
 * <p>类型：class；源文件：DictMvcTest.java</p>
 * <p>创建时间：2026/12/30 20:25</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class DictMvcTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DictKey CHANNEL = new DictKey("channel", "01");
    private static final DictKey STORE = new DictKey("channel", "02");
    private static final DictKey STATUS = new DictKey("sys.order_status", "01");
    private final Orders orders = new Orders();
    private final AtomicInteger businessCalls = new AtomicInteger();
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DictAutoConfiguration.class))
            .withPropertyValues("stronger.dict.enum-packages=io.stronger.dict.fixture")
            .withUserConfiguration(WebConfig.class)
            .withBean(Orders.class, () -> orders);

    private WebApplicationContextRunner withBusiness() {
        return runner.withBean(DictProvider.class, () -> keys -> {
            businessCalls.incrementAndGet();
            assertFalse(keys.stream().anyMatch(k -> k.type().startsWith("sys.")));
            return keys.contains(CHANNEL) ? Map.of(CHANNEL, "小程序") : Map.of();
        });
    }

    @Test
    void batchesOneHundredOrdersAndPreservesEveryPosition() {
        final var rows = new ArrayList<Order>();
        for (int i = 0; i < 100; i++) {
            rows.add(new Order(List.of("0", "01", "1").get(i % 3), i % 2 == 0 ? "01" : "02"));
        }
        orders.body = WrapperResponse.success(rows);
        runner.withUserConfiguration(CountingConfig.class).run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            final var response = mvc.perform(get("/orders")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("0")).andExpect(jsonPath("$.message").value("SUCCESS"))
                    .andReturn().getResponse();
            final var data = JSON.readTree(response.getContentAsByteArray()).path("data");
            assertEquals(100, data.size());
            for (int i = 0; i < 100; i++) {
                assertEquals(rows.get(i).status, data.get(i).path("status").asText());
                assertEquals(rows.get(i).channel, data.get(i).path("channel").asText());
                assertEquals(List.of("待支付", "已支付", "已取消").get(i % 3), data.get(i).path("statusLabel").asText());
                assertEquals(i % 2 == 0 ? "小程序" : "门店", data.get(i).path("channelName").asText());
            }
            final var counts = context.getBean(CountingConfig.class);
            assertEquals(1, counts.batches);
            assertEquals(1, counts.business);
            assertEquals(1, counts.reads);
        });
    }

    @Test
    void ignoresEmptyBatchesAndOnlyUnwrapsSuccessfulData() {
        withBusiness().run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            for (final Object body : new Object[]{null, List.of(), WrapperResponse.success(null),
                    WrapperResponse.success(List.of()), new WrapperResponse<>("OK", "failed", new Order("01", "01"))}) {
                orders.body = body;
                final String before = body == null ? "" : JSON.writeValueAsString(body);
                mvc.perform(get("/orders")).andExpect(content().string(before));
            }
            for (final String code : new String[]{null, "", " "}) {
                final var row = new Order(code, code);
                orders.body = row;
                mvc.perform(get("/orders")).andExpect(status().isOk());
                assertNull(row.statusLabel);
                assertNull(row.channelName);
                assertEquals(code, row.channel);
            }
            assertEquals(0, businessCalls.get());
            final var unknown = new Order("99", "99");
            orders.body = List.of(unknown);
            mvc.perform(get("/orders")).andExpect(status().isOk());
            assertNull(unknown.statusLabel);
            assertNull(unknown.channelName);
            assertEquals(1, businessCalls.get());
            orders.body = new WrapperResponse<>("0", "自定义", new Order("01", "01"));
            mvc.perform(get("/orders")).andExpect(jsonPath("$.message").value("自定义"))
                    .andExpect(jsonPath("$.data.statusLabel").value("已支付"));
        });
    }

    @Test
    void skipsUnmarkedDisabledNonJsonDownloadAndStreaming() {
        final var row = new Order("01", "01");
        orders.body = row;
        withBusiness().run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            mvc.perform(get("/plain")).andExpect(jsonPath("$.statusLabel").value("old"));
            mvc.perform(get("/download")).andExpect(jsonPath("$.channelName").value("old"));
            mvc.perform(get("/text")).andExpect(content().string("text"));
            final var stream = mvc.perform(get("/stream")).andExpect(request().asyncStarted()).andReturn();
            mvc.perform(asyncDispatch(stream)).andExpect(content().string("stream"));
        });
        withBusiness().withPropertyValues("stronger.dict.enabled=false").run(context ->
                MockMvcBuilders.webAppContextSetup(context).build().perform(get("/orders"))
                        .andExpect(jsonPath("$.channelName").value("old")));
        assertEquals(0, businessCalls.get());
        assertEquals("old", row.statusLabel);
    }

    @Test
    void failsEntireBatchWithoutRetryAndPreservesTimeout() {
        final var timeout = new IllegalStateException("timeout");
        final var known = new DictLoadException("incomplete");
        assertFailure(runner, null, null);
        assertFailure(runner.withBean(DictProvider.class, () -> keys -> {
            businessCalls.incrementAndGet();
            throw timeout;
        }), timeout, null);
        assertFailure(runner.withBean(DictProvider.class, () -> keys -> {
            businessCalls.incrementAndGet();
            throw known;
        }), null, known);
        assertFailure(runner.withBean(DictProvider.class, () -> keys -> {
            businessCalls.incrementAndGet();
            return Map.of(STATUS, "越界");
        }), null, null);
        assertEquals(3, businessCalls.get());
    }

    private void assertFailure(final WebApplicationContextRunner app, final Throwable cause,
                               final DictLoadException original) {
        final var row = new Order("01", "01");
        orders.body = List.of(row);
        orders.failure = null;
        app.run(context -> MockMvcBuilders.webAppContextSetup(context).build().perform(get("/orders"))
                .andExpect(status().isServiceUnavailable()).andExpect(content().string("failed")));
        assertNotNull(orders.failure);
        if (cause != null) {
            assertSame(cause, orders.failure.getCause());
        }
        if (original != null) {
            assertSame(original, orders.failure);
        }
        assertEquals("old", row.channelName);
        assertEquals("old", row.statusLabel);
    }

    @Test
    void fillsBeforeJacksonAndFastjsonAndNeverQueriesDuringSerialization() {
        withBusiness().run(context -> {
            final var advice = context.getBean(DictResponseBodyAdvice.class);
            final var fast = new FastJsonHttpMessageConverter();
            fast.setSupportedMediaTypes(List.of(MediaType.APPLICATION_JSON));
            final var jacksonMvc = MockMvcBuilders.webAppContextSetup(context).build();
            final var fastMvc = MockMvcBuilders.standaloneSetup(orders).setControllerAdvice(advice)
                    .setMessageConverters(fast).build();
            for (final MockMvc mvc : List.of(jacksonMvc, fastMvc)) {
                orders.body = new Order("01", "01");
                final int before = businessCalls.get();
                final var result = mvc.perform(get("/orders"))
                        .andExpect(status().isOk()).andReturn().getResponse();
                final var tree = JSON.readTree(result.getContentAsByteArray());
                assertEquals("已支付", tree.get("statusLabel").asText());
                assertEquals("小程序", tree.get("channelName").asText());
                assertEquals("01", tree.get("channel").asText());
                for (int i = 0; i < 2; i++) {
                    final byte[] bytes = mvc == fastMvc ? com.alibaba.fastjson2.JSON.toJSONBytes(orders.body)
                            : JSON.writeValueAsBytes(orders.body);
                    assertEquals(tree, JSON.readTree(bytes));
                }
                assertEquals(before + 1, businessCalls.get());
            }
        });
    }

    @Test
    void replacesOnlyTheDictionaryAdvice() {
        orders.body = new Order("01", "01");
        withBusiness().withUserConfiguration(CustomAdvice.class).run(context -> {
            assertThat(context).hasSingleBean(DictResponseBodyAdvice.class).doesNotHaveBean("dictResponseBodyAdvice");
            MockMvcBuilders.webAppContextSetup(context).build().perform(get("/orders"))
                    .andExpect(jsonPath("$.channelName").value("小程序"));
            assertEquals(1, businessCalls.get());
        });
    }

    @Test
    void isolatesConcurrentRequestsAndSeesRefreshedData() {
        final var barrier = new CyclicBarrier(2);
        final var current = new ThreadLocal<String>();
        runner.withBean(DictProvider.class, () -> keys -> {
            final String label = current.get();
            if (!"updated".equals(label)) {
                try {
                    barrier.await(5, TimeUnit.SECONDS);
                } catch (final Exception failure) {
                    throw new AssertionError(failure);
                }
            }
            return Map.of(CHANNEL, label);
        }).run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            try (final var executor = Executors.newFixedThreadPool(2)) {
                final var first = executor.submit(() -> load(mvc, current, "first"));
                final var second = executor.submit(() -> load(mvc, current, "second"));
                assertEquals("first", first.get());
                assertEquals("second", second.get());
                assertEquals("updated", load(mvc, current, "updated"));
            }
        });
    }

    private static String load(final MockMvc mvc, final ThreadLocal<String> current, final String label) throws Exception {
        current.set(label);
        try {
            final var response = mvc.perform(get("/fresh")).andReturn().getResponse();
            return JSON.readTree(response.getContentAsByteArray()).path("channelName").asText();
        } finally {
            current.remove();
        }
    }

    /**
     * 以业务应用的方式启用标准 MVC 转换器
     *
     * <p>类型：class；源文件：DictMvcTest.java</p>
     * <p>创建时间：2026/12/30 20:25</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @EnableWebMvc
    static class WebConfig {
    }

    /**
     * 验证显式声明的响应组件替换默认组件
     *
     * <p>类型：class；源文件：DictMvcTest.java</p>
     * <p>创建时间：2026/12/30 20:25</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class CustomAdvice {

        @Bean
        DictResponseBodyAdvice custom(final DictRegistry registry, final DictResolver resolver,
                                      final ObjectProvider<RequestMappingHandlerAdapter> adapters) {
            return new DictResponseBodyAdvice(registry, resolver, adapters);
        }
    }

    /**
     * 分别记录整批解析、业务委托和按类型模拟读取
     *
     * <p>类型：class；源文件：DictMvcTest.java</p>
     * <p>创建时间：2026/12/30 20:25</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class CountingConfig {
        int batches;
        int business;
        int reads;

        @Bean
        DictResolver countingResolver(final DictRegistry registry) {
            final var route = new RoutingDictProvider(registry.system(), keys -> {
                business++;
                assertEquals(Set.of(CHANNEL, STORE), keys);
                assertThrows(UnsupportedOperationException.class, keys::clear);
                reads += (int) keys.stream().map(DictKey::type).distinct().count();
                return Map.of(CHANNEL, "小程序", STORE, "门店");
            });
            return new DictResolver(keys -> {
                batches++;
                assertEquals(5, keys.size());
                return route.load(keys);
            });
        }
    }

    /**
     * 提供普通、下载、流式与异常响应的控制器
     *
     * <p>类型：class；源文件：DictMvcTest.java</p>
     * <p>创建时间：2026/12/30 20:25</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @RestController
    static class Orders {
        Object body;
        DictLoadException failure;

        @GetMapping("/orders")
        @DictTranslate
        public Object orders() {
            return body;
        }

        @GetMapping("/fresh")
        @DictTranslate
        public Order fresh() {
            return new Order("01", "01");
        }

        @GetMapping("/plain")
        public Object plain() {
            return body;
        }

        @GetMapping("/download")
        @DictTranslate
        public ResponseEntity<Object> download() {
            return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment").body(body);
        }

        @GetMapping(value = "/text", produces = MediaType.TEXT_PLAIN_VALUE)
        @DictTranslate
        public String text() {
            return "text";
        }

        @GetMapping("/stream")
        @DictTranslate
        public StreamingResponseBody stream() {
            return output -> output.write("stream".getBytes(StandardCharsets.UTF_8));
        }

        @ExceptionHandler(DictLoadException.class)
        public ResponseEntity<String> handle(final DictLoadException exception) {
            failure = exception;
            return ResponseEntity.status(503).body("failed");
        }
    }

    /**
     * 包含两种字典来源和初始标签的订单响应
     *
     * <p>类型：class；源文件：DictMvcTest.java</p>
     * <p>创建时间：2026/12/30 20:25</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public static class Order {
        @EnumDict(OrderStatus.class)
        private final String status;
        @BizDict(value = "channel", target = "channelName")
        private final String channel;
        private String statusLabel = "old";
        private String channelName = "old";

        Order(final String status, final String channel) {
            this.status = status;
            this.channel = channel;
        }

        public String getStatus() { return status; }
        public String getChannel() { return channel; }
        public String getStatusLabel() { return statusLabel; }
        public String getChannelName() { return channelName; }
        public void setStatusLabel(final String label) { statusLabel = label; }
        public void setChannelName(final String label) { channelName = label; }
    }
}
