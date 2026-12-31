package io.stronger.dict.config;

import io.stronger.dict.DictEnum;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictLoadException;
import io.stronger.dict.DictProvider;
import io.stronger.dict.DictResolver;
import io.stronger.dict.RoutingDictProvider;
import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.DictOutput;
import io.stronger.dict.annotation.DictTranslate;
import io.stronger.dict.annotation.EnumDict;
import io.stronger.dict.annotation.SystemDict;
import io.stronger.dict.fixture.OrderStatus;
import io.stronger.dict.web.DictResponseBodyAdvice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证字典装配边界、枚举声明和应用提供方选择
 *
 * <p>类型：class；源文件：DictConfigurationTest.java</p>
 * <p>创建时间：2026/12/30 20:22</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class DictConfigurationTest {

    private static final String PACKAGES = "stronger.dict.enum-packages=";
    private static final DictKey PAID = new DictKey("sys.order_status", "01");
    private static final DictKey CHANNEL = new DictKey("channel", "01");
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DictAutoConfiguration.class))
            .withInitializer(context -> AutoConfigurationPackages.register(
                    (BeanDefinitionRegistry) context.getBeanFactory(), "io.stronger.dict.fixture"));

    @Test
    void declaresRuntimeContracts() throws Exception {
        final var annotations = Map.of(SystemDict.class, ElementType.TYPE, EnumDict.class, ElementType.FIELD,
                BizDict.class, ElementType.FIELD, DictTranslate.class, ElementType.METHOD);
        annotations.forEach((type, target) -> {
            assertEquals(RetentionPolicy.RUNTIME, type.getAnnotation(Retention.class).value());
            assertArrayEquals(new ElementType[]{target}, type.getAnnotation(Target.class).value());
        });
        assertEquals(DictOutput.PROPERTY, DictTranslate.class.getMethod("output").getDefaultValue());
        assertEquals(Class.class, EnumDict.class.getMethod("value").getReturnType());
        assertEquals(String.class, BizDict.class.getMethod("value").getReturnType());
        assertEquals("", EnumDict.class.getMethod("target").getDefaultValue());
        assertEquals("", BizDict.class.getMethod("target").getDefaultValue());
    }

    @Test
    void createsOneIndexAndDefersMissingBusinessUntilNeeded() {
        final int before = OrderStatus.READS.get();
        runner.run(context -> {
            assertThat(context).hasSingleBean(DictResolver.class).hasSingleBean(DictResponseBodyAdvice.class)
                    .doesNotHaveBean(DictProvider.class);
            final var resolver = context.getBean(DictResolver.class);
            assertEquals("已支付", resolver.resolve(List.of(PAID)).get(PAID));
            assertEquals("已支付", resolver.resolve(List.of(PAID)).get(PAID));
            assertTrue(resolver.resolve(List.of(new DictKey(PAID.type(), "99"))).isEmpty());
            assertThrows(DictLoadException.class, () -> resolver.resolve(List.of(PAID, CHANNEL)));
            assertEquals(before + 3, OrderStatus.READS.get());
        });
    }

    @Test
    void explicitPackagesOverrideAndOverlapOnlyOnce() {
        runner.withPropertyValues(PACKAGES + "io.stronger.dict.config").run(context ->
                assertThrows(IllegalArgumentException.class,
                        () -> context.getBean(DictRegistry.class).typeOf(OrderStatus.class)));
        runner.withPropertyValues(PACKAGES + "io.stronger.dict,io.stronger.dict.fixture").run(context ->
                assertEquals(PAID.type(), context.getBean(DictRegistry.class).typeOf(OrderStatus.class)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ordinary", "contract", "prefix", "empty", "code", "label", "duplicate", "type"})
    void rejectsInvalidRegistrationAtStartup(final String profile) {
        runner.withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles(profile))
                .withPropertyValues(PACKAGES + "io.stronger.dict.config,io.stronger.dict.fixture")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(IllegalArgumentException.class)
                        .hasStackTraceContaining("系统字典注册失败"));
    }

    @Test
    void disabledOrNonMvcBacksOffWithoutScanning() {
        final DictProvider user = keys -> Map.of();
        runner.withPropertyValues("stronger.dict.enabled=false", PACKAGES + "*")
                .withBean(DictProvider.class, () -> user)
                .run(context -> {
                    assertSame(user, context.getBean(DictProvider.class));
                    assertThat(context).doesNotHaveBean(DictRegistry.class).doesNotHaveBean(DictResolver.class)
                            .doesNotHaveBean(DictResponseBodyAdvice.class);
                });
        runner.withClassLoader(new FilteredClassLoader("org.springframework.web.servlet"))
                .run(context -> assertThat(context).doesNotHaveBean(DictRegistry.class)
                        .doesNotHaveBean("dictResponseBodyAdvice"));
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DictAutoConfiguration.class))
                .run(context -> assertThat(context).doesNotHaveBean(DictRegistry.class));
    }

    @Test
    void requiresUniqueBusinessCandidateAndUsesPrimaryOnce() {
        final var calls = new AtomicInteger();
        final var multiple = runner.withBean("first", DictProvider.class, () -> keys -> fail());
        multiple.withBean("second", DictProvider.class, () -> keys -> Map.of())
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoUniqueBeanDefinitionException.class));
        multiple.withBean("chosen", DictProvider.class, () -> keys -> {
            calls.incrementAndGet();
            assertEquals(Set.of(CHANNEL), keys);
            return Map.of(CHANNEL, "小程序");
        }, definition -> definition.setPrimary(true)).run(context -> {
            assertEquals("小程序", context.getBean(DictResolver.class).resolve(List.of(CHANNEL, PAID)).get(CHANNEL));
            assertEquals(1, calls.get());
        });
    }

    @Test
    void allowsCustomResolverWithSharedIndex() {
        final var calls = new AtomicInteger();
        runner.withUserConfiguration(CustomResolver.class).withBean(AtomicInteger.class, () -> calls)
                .run(context -> {
                    assertThat(context).hasSingleBean(DictResolver.class).doesNotHaveBean("strongerDictResolver");
                    final var result = context.getBean(DictResolver.class).resolve(List.of(PAID, CHANNEL));
                    assertEquals(Map.of(PAID, "已支付", CHANNEL, "自定义"), result);
                    assertEquals(1, calls.get());
                });
    }

    /**
     * 在应用侧复用注册表构造独立解析器
     *
     * <p>类型：class；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    static class CustomResolver {

        @Bean
        DictResolver custom(final DictRegistry registry, final AtomicInteger calls) {
            return new DictResolver(new RoutingDictProvider(registry.system(), keys -> {
                assertEquals(Set.of(CHANNEL), keys);
                calls.incrementAndGet();
                return Map.of(CHANNEL, "自定义");
            }));
        }
    }

    /**
     * 验证普通类不能声明系统字典
     *
     * <p>类型：class；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("ordinary")
    @SystemDict("sys.bad")
    static class Ordinary {
    }

    /**
     * 验证缺失字典契约的枚举
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("contract")
    @SystemDict("sys.bad")
    enum MissingContract { A }

    /**
     * 测试非法类型名的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("prefix")
    @SystemDict("bad")
    enum BadType implements DictEnum {
        A;

        @Override
        public String getCode() {
            return "1";
        }

        @Override
        public String getLabel() {
            return "测试";
        }
    }

    /**
     * 测试空枚举的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("empty")
    @SystemDict("sys.bad")
    enum NoItems implements DictEnum {
        ;

        @Override
        public String getCode() {
            return "1";
        }

        @Override
        public String getLabel() {
            return "测试";
        }
    }

    /**
     * 测试空白编码的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("code")
    @SystemDict("sys.bad")
    enum BlankCode implements DictEnum {
        A;

        @Override
        public String getCode() {
            return " ";
        }

        @Override
        public String getLabel() {
            return "测试";
        }
    }

    /**
     * 测试空白标签的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("label")
    @SystemDict("sys.bad")
    enum BlankLabel implements DictEnum {
        A;

        @Override
        public String getCode() {
            return "1";
        }

        @Override
        public String getLabel() {
            return " ";
        }
    }

    /**
     * 测试同类型重复编码的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("duplicate")
    @SystemDict("sys.bad")
    enum DuplicateCode implements DictEnum {
        A, B;

        @Override
        public String getCode() {
            return "1";
        }

        @Override
        public String getLabel() {
            return "测试";
        }
    }

    /**
     * 测试重复系统类型的启动校验
     *
     * <p>类型：enum；源文件：DictConfigurationTest.java</p>
     * <p>创建时间：2026/12/30 20:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    @Profile("type")
    @SystemDict("sys.order_status")
    enum DuplicateType implements DictEnum {
        A;

        @Override
        public String getCode() {
            return "1";
        }

        @Override
        public String getLabel() {
            return "测试";
        }
    }
}
