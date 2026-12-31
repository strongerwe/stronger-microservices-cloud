package io.stronger.dict.web;

import com.alibaba.fastjson2.support.spring6.http.converter.FastJsonHttpMessageConverter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonView;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import io.stronger.common.WrapperResponse;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictProvider;
import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.DictOutput;
import io.stronger.dict.annotation.DictTranslate;
import io.stronger.dict.annotation.EnumDict;
import io.stronger.dict.config.DictAutoConfiguration;
import io.stronger.dict.fixture.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.json.MappingJacksonValue;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 验证按方法追加标签时的命名、可见性及转换器限制
 *
 * <p>类型：class；源文件：JacksonAppendTest.java</p>
 * <p>创建时间：2026/12/30 20:26</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class JacksonAppendTest {

    private final Api api = new Api();
    private final AtomicInteger calls = new AtomicInteger();
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DictAutoConfiguration.class))
            .withUserConfiguration(DictMvcTest.WebConfig.class)
            .withPropertyValues("stronger.dict.enum-packages=io.stronger.dict.fixture")
            .withBean(Api.class, () -> api)
            .withBean(DictProvider.class, () -> keys -> {
                calls.incrementAndGet();
                final var key = new DictKey("channel", "01");
                assertEquals(Set.of(key), keys);
                return Map.of(key, "小程序");
            });

    @Test
    void usesBootConverterBeforeMvcFallback() {
        new WebApplicationContextRunner().withUserConfiguration(BootConfig.class)
                .withPropertyValues("stronger.dict.enum-packages=io.stronger.dict.fixture",
                        "spring.jackson.property-naming-strategy=SNAKE_CASE")
                .withBean(Api.class, () -> api)
                .withBean(DictProvider.class, () -> keys -> Map.of(new DictKey("channel", "01"), "小程序"))
                .run(context -> {
                    api.body = new Row();
                    MockMvcBuilders.webAppContextSetup(context).build().perform(get("/append"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.private_code").value("***"))
                            .andExpect(jsonPath("$.display").value("小程序"))
                            .andExpect(jsonPath("$.order_stateLabel").value("已支付"));
                });
    }

    /**
     * 使用 Boot 原生自动装配验证默认转换器顺序
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:28</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @EnableAutoConfiguration
    static class BootConfig {
    }

    @Test
    void appendsAtVisibleLocationsAndHonorsRenameAndTarget() {
        runner.run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            final var row = new Row();
            api.body = row;
            mvc.perform(get("/append")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.order_state").value("01"))
                    .andExpect(jsonPath("$.order_stateLabel").value("已支付"))
                    .andExpect(jsonPath("$.display").value("小程序"))
                    .andExpect(jsonPath("$.hidden").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.hiddenLabel").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.privateCode").value("***"))
                    .andExpect(jsonPath("$.privateCodeLabel").doesNotHaveJsonPath());
            api.body = List.of(row, row);
            mvc.perform(get("/append")).andExpect(jsonPath("$[1].display").value("小程序"));
            api.body = WrapperResponse.success(List.of(row));
            mvc.perform(get("/append")).andExpect(jsonPath("$.code").value("0"))
                    .andExpect(jsonPath("$.data[0].order_stateLabel").value("已支付"));
            assertEquals("01", row.getStatus());
            assertEquals("01", row.getChannel());
            assertEquals(3, calls.get());
        });
    }

    @Test
    void rejectsConflictsAndRestrictedOutputsBeforeBusinessQuery() {
        runner.run(context -> {
            final var mvc = MockMvcBuilders.webAppContextSetup(context).build();
            api.body = List.of(new Row(), new Colliding());
            rejected(mvc, "/append");
            api.body = new Row();
            rejected(mvc, "/view");
            final var filtered = new MappingJacksonValue(new Row());
            filtered.setFilters(new SimpleFilterProvider());
            api.body = filtered;
            rejected(mvc, "/append");
            api.body = new Rewritten();
            rejected(mvc, "/append");
            api.body = new Row();
            final var fast = MockMvcBuilders.standaloneSetup(api)
                    .setControllerAdvice(context.getBean(DictResponseBodyAdvice.class))
                    .setMessageConverters(new FastJsonHttpMessageConverter()).build();
            rejected(fast, "/append");
            context.getBean(RequestMappingHandlerAdapter.class).getMessageConverters()
                    .add(new MappingJackson2HttpMessageConverter());
            rejected(mvc, "/append");
        });
        assertEquals(0, calls.get());
    }

    private static void rejected(final MockMvc mvc, final String path) {
        assertThatThrownBy(() -> mvc.perform(get(path).accept(MediaType.APPLICATION_JSON)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    /**
     * 提供显式开启追加模式的常规和受限接口
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @RestController
    static class Api {
        Object body;

        @GetMapping("/append")
        @DictTranslate(output = DictOutput.APPEND)
        public Object append() { return body; }

        @GetMapping("/view")
        @JsonView(Row.class)
        @DictTranslate(output = DictOutput.APPEND)
        public Object view() { return body; }
    }

    /**
     * 提供重命名、忽略和遮蔽的编码字段
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Row {
        @EnumDict(OrderStatus.class)
        @JsonProperty("order_state")
        private final String status = "01";
        @BizDict(value = "channel", target = "display")
        private final String channel = "01";
        @JsonIgnore
        @BizDict("hidden")
        private final String hidden = "hidden";
        @JsonSerialize(using = Mask.class)
        @BizDict("private")
        private final String privateCode = "private";

        public String getStatus() { return status; }
        public String getChannel() { return channel; }
        public String getHidden() { return hidden; }
        public String getPrivateCode() { return privateCode; }
    }

    /**
     * 提供值为空却已经存在的同名输出
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Colliding extends Row {
        public String getDisplay() { return null; }
    }

    /**
     * 使用对象序列化器模拟无法确认原始结构的响应
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @JsonSerialize(using = Mask.class)
    static class Rewritten extends Row {
    }

    /**
     * 将待保护的数据替换为固定标记
     *
     * <p>类型：class；源文件：JacksonAppendTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public static class Mask extends JsonSerializer<Object> {
        @Override
        public void serialize(final Object value, final JsonGenerator output, final SerializerProvider serializers)
                throws IOException {
            output.writeString("***");
        }
    }
}
