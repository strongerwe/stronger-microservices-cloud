package io.stronger.dict.web;

import io.stronger.dict.DictEnum;
import io.stronger.dict.DictProvider;
import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.EnumDict;
import io.stronger.dict.config.DictAutoConfiguration;
import io.stronger.dict.fixture.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证最后一行映射非法时不会读取业务源或提前写入前序行
 *
 * <p>类型：class；源文件：DictMappingTest.java</p>
 * <p>创建时间：2026/12/30 20:26</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class DictMappingTest {

    @Test
    void validatesEveryMappingBeforeAnyLoad() {
        final var calls = new AtomicInteger();
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DictAutoConfiguration.class))
                .withPropertyValues("stronger.dict.enum-packages=io.stronger.dict.fixture")
                .withBean(DictProvider.class, () -> keys -> {
                    calls.incrementAndGet();
                    return java.util.Map.of();
                }).run(context -> {
                    final var advice = context.getBean(DictResponseBodyAdvice.class);
                    final var method = new MethodParameter(DictMvcTest.Orders.class.getMethod("orders"), -1);
                    final var first = new DictMvcTest.Order("01", "private-value");
                    for (final Object bad : List.of(new Dual(), new Blank(), new Reserved(), new MissingEnum(),
                            new Unreadable(), new Missing(), new ReadOnly(), new WrongType(), new Overwrite(),
                            new Conflict())) {
                        assertThatThrownBy(() -> advice.beforeBodyWrite(List.of(first, bad), method,
                                MediaType.APPLICATION_JSON, MappingJackson2HttpMessageConverter.class,
                                null, new ServletServerHttpResponse(new MockHttpServletResponse())))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining(bad.getClass().getName() + ".")
                                .hasMessageNotContaining("private-value");
                        assertEquals("old", first.getChannelName());
                        assertEquals("old", first.getStatusLabel());
                        assertEquals(0, calls.get());
                    }
                });
    }

    /**
     * 模拟缺失系统注册的枚举
     *
     * <p>类型：enum；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    enum Unregistered implements DictEnum {
        A;

        @Override
        public String getCode() { return "A"; }

        @Override
        public String getLabel() { return "甲"; }
    }

    /**
     * 为错误映射提供有效的读写方法
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Base {
        public String getCode() { return "test"; }
        public void setCode(final String value) { }
        public void setCodeLabel(final String value) { }
    }

    /**
     * 同一字段同时声明两种来源
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Dual extends Base {
        @EnumDict(OrderStatus.class) @BizDict("channel") String code;
    }

    /**
     * 业务类型为空白
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Blank extends Base {
        @BizDict(" ") String code;
    }

    /**
     * 业务类型使用系统保留前缀
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Reserved extends Base {
        @BizDict("sys.x") String code;
    }

    /**
     * 指定的系统枚举未注册
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class MissingEnum extends Base {
        @EnumDict(Unregistered.class) String code;
    }

    /**
     * 编码没有读取方法
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Unreadable extends Base {
        @BizDict(value = "x", target = "codeLabel") String unreadable;
    }

    /**
     * 无法找到指定的标签属性
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Missing extends Base {
        @BizDict(value = "x", target = "missing") String code;
    }

    /**
     * 目标属性只有读取方法
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class ReadOnly extends Base {
        @BizDict(value = "x", target = "name") String code;
        public String getName() { return "old"; }
    }

    /**
     * 目标属性的类型不匹配
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class WrongType extends Base {
        @BizDict(value = "x", target = "number") String code;
        public void setNumber(final int value) { }
    }

    /**
     * 标签会覆盖编码本身
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Overwrite extends Base {
        @BizDict(value = "x", target = "code") String code;
    }

    /**
     * 两个编码共享同一个目标属性
     *
     * <p>类型：class；源文件：DictMappingTest.java</p>
     * <p>创建时间：2026/12/30 20:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class Conflict extends Base {
        @BizDict("x") String code;
        @BizDict(value = "y", target = "codeLabel") String another;
        public String getAnother() { return "test"; }
    }
}
