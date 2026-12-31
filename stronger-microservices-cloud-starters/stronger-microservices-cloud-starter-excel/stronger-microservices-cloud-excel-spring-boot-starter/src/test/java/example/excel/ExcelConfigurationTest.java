package example.excel;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelSheet;
import io.stronger.excel.spring.config.ExcelAutoConfiguration;
import io.stronger.excel.spring.config.ExcelProperties;
import io.stronger.excel.spring.config.ExcelWebAutoConfiguration;
import io.stronger.excel.spring.web.DefaultExcelDownloads;
import io.stronger.excel.spring.web.ExcelDownloads;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static example.excel.Samples.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证公开注解、可选依赖、上下文生命周期和服务退让
 *
 * <p>类型：class；源文件：ExcelConfigurationTest.java</p>
 * <p>创建时间：2026/12/31 22:19</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelConfigurationTest {

    private static final AutoConfigurations CONFIG = AutoConfigurations.of(
            ExcelWebAutoConfiguration.class, ExcelAutoConfiguration.class);
    private final WebApplicationContextRunner mvc = new WebApplicationContextRunner().withConfiguration(CONFIG);

    @Test
    void runtimeContracts() throws Exception {
        Map.of(ExcelSheet.class, ElementType.TYPE, ExcelColumn.class, ElementType.FIELD,
                ExcelDict.class, ElementType.FIELD).forEach((annotation, target) -> {
            assertEquals(RetentionPolicy.RUNTIME, annotation.getAnnotation(Retention.class).value());
            assertArrayEquals(new ElementType[]{target}, annotation.getAnnotation(Target.class).value());
            for (final var method : annotation.getDeclaredMethods()) {
                if (!List.of("enumClass", "labelHeader").contains(method.getName())) {
                    assertNull(method.getDefaultValue());
                }
            }
        });
        assertNull(ExcelDict.class.getMethod("mode").getDefaultValue());
    }

    private static void basic(final StrongerExcel excel) {
        final var row = new Plain();
        row.setId("001");
        final var bytes = write(excel, Plain.class, List.of(row));
        assertEquals(1, excel.read(new ByteArrayInputStream(bytes), Plain.class, (v, n) -> null,
                batch -> assertEquals("001", batch.rows().getFirst().value().getId())).acknowledgedRows());
        excel.writeTemplate(OutputStream.nullOutputStream(), Local.class);
    }

    @Test
    void activatesOnlyOnMvc() {
        final var plain = new ApplicationContextRunner().withConfiguration(CONFIG);
        plain.run(ctx -> {
            assertThat(ctx).hasSingleBean(StrongerExcel.class).doesNotHaveBean(ExcelDownloads.class);
            basic(ctx.getBean(StrongerExcel.class));
        });
        for (final var missing : List.of("jakarta.servlet", "org.springframework.web.servlet")) {
            plain.withClassLoader(new FilteredClassLoader(missing)).run(ctx -> {
                assertThat(ctx).doesNotHaveBean(ExcelDownloads.class);
                basic(ctx.getBean(StrongerExcel.class));
            });
        }
        mvc.withClassLoader(new FilteredClassLoader("org.springframework.web.servlet")).run(ctx -> {
            assertThat(ctx).doesNotHaveBean(ExcelDownloads.class);
            basic(ctx.getBean(StrongerExcel.class));
        });
        final var reactive = new ReactiveWebApplicationContextRunner().withConfiguration(CONFIG)
                .withClassLoader(new FilteredClassLoader("jakarta.servlet", "org.springframework.web.servlet"));
        reactive.run(ctx -> {
            assertThat(ctx).hasSingleBean(StrongerExcel.class).doesNotHaveBean(ExcelDownloads.class);
            basic(ctx.getBean(StrongerExcel.class));
        });
        for (final var property : List.of("stronger.excel.enabled=false", "stronger.excel.web.enabled=false")) {
            final boolean disabled = property.equals("stronger.excel.enabled=false");
            plain.withPropertyValues(property).run(ctx ->
                    assertEquals(!disabled, ctx.containsBean("strongerExcel")));
            reactive.withPropertyValues(property).run(ctx -> {
                assertEquals(!disabled, ctx.containsBean("strongerExcel"));
                assertThat(ctx).doesNotHaveBean(ExcelDownloads.class);
            });
        }
    }

    @Test
    void defaultsAndSwitches() {
        mvc.run(ctx -> {
            assertThat(ctx).hasSingleBean(StrongerExcel.class).hasBean("strongerExcel")
                    .hasSingleBean(ExcelDownloads.class).hasBean("excelDownloads")
                    .doesNotHaveBean(ExcelDictOptionsProvider.class);
            final var properties = ctx.getBean(ExcelProperties.class);
            assertTrue(properties.enabled() && properties.web().enabled());
        });
        mvc.withPropertyValues("stronger.excel.web.enabled=false").run(ctx -> {
            assertThat(ctx).doesNotHaveBean(ExcelDownloads.class);
            assertFalse(ctx.getBean(ExcelProperties.class).web().enabled());
            basic(ctx.getBean(StrongerExcel.class));
        });
        mvc.withPropertyValues("stronger.excel.enabled=false").run(ctx ->
                assertThat(ctx).doesNotHaveBean(StrongerExcel.class).doesNotHaveBean(ExcelDownloads.class));
    }

    @Test
    void respectsReplacementsAndPrimary() {
        final var calls = new AtomicInteger();
        final var selected = new AtomicInteger();
        final var custom = excel(types -> {
            calls.incrementAndGet();
            return OPTIONS.loadOptions(types);
        });
        final var other = excel(types -> {
            selected.incrementAndGet();
            return OPTIONS.loadOptions(types);
        });
        final var downloads = new DefaultExcelDownloads(custom);
        final var first = mvc.withBean("custom", StrongerExcel.class, () -> custom);
        final var web = mvc.withBean("files", ExcelDownloads.class, () -> downloads);
        first.run(ctx -> {
            assertThat(ctx).hasSingleBean(StrongerExcel.class).doesNotHaveBean("strongerExcel");
            ctx.getBean(ExcelDownloads.class).template(new MockHttpServletResponse(), "订单", Order.class);
            assertEquals(1, calls.get());
        });
        web.run(ctx -> {
            assertThat(ctx).hasSingleBean(ExcelDownloads.class).doesNotHaveBean("excelDownloads");
            assertSame(downloads, ctx.getBean(ExcelDownloads.class));
        });
        web.withBean("custom", StrongerExcel.class, () -> custom)
                .withPropertyValues("stronger.excel.enabled=false").run(ctx -> {
                    assertSame(custom, ctx.getBean(StrongerExcel.class));
                    assertSame(downloads, ctx.getBean(ExcelDownloads.class));
                });
        first.withBean("other", StrongerExcel.class, () -> other)
                .run(ctx -> assertThat(ctx).doesNotHaveBean(ExcelDownloads.class));
        first.withBean("other", StrongerExcel.class, () -> other, def -> def.setPrimary(true)).run(ctx -> {
            ctx.getBean(ExcelDownloads.class).template(new MockHttpServletResponse(), "订单", Order.class);
            assertEquals(1, selected.get());
            assertEquals(1, calls.get());
        });
    }

    @Test
    void selectsOptionsOnlyForBusinessColumns() {
        mvc.run(ctx -> {
            basic(ctx.getBean(StrongerExcel.class));
            final var response = new MockHttpServletResponse();
            final var error = assertThrows(ExcelDictException.class, () -> ctx.getBean(ExcelDownloads.class)
                    .export(response, "订单", Order.class, () -> fail()));
            assertEquals(ExcelDictException.Reason.MISSING_PROVIDER, error.reason());
            assertTrue(response.getHeaderNames().isEmpty());
        });
        final var calls = new AtomicInteger();
        final var one = mvc.withBean("one", ExcelDictOptionsProvider.class, () -> types -> fail());
        one.withBean("two", ExcelDictOptionsProvider.class, () -> types -> fail()).run(ctx -> {
            final var excel = ctx.getBean(StrongerExcel.class);
            basic(excel);
            final var response = new MockHttpServletResponse();
            final var error = assertThrows(IllegalStateException.class, () -> ctx.getBean(ExcelDownloads.class)
                    .export(response, "订单", Order.class, () -> fail()));
            assertInstanceOf(NoUniqueBeanDefinitionException.class, error.getCause());
            assertThat(error.getMessage()).contains("@Primary");
            assertTrue(response.getHeaderNames().isEmpty());
            final var input = new ByteArrayInputStream(new byte[25]);
            assertThrows(IllegalStateException.class, () -> excel.read(input, Order.class,
                    (v, n) -> fail(), batch -> fail()));
            assertEquals(25, input.available());
        });
        one.withBean("two", ExcelDictOptionsProvider.class, () -> types -> {
            calls.incrementAndGet();
            return OPTIONS.loadOptions(types);
        }, def -> def.setPrimary(true)).run(ctx -> {
            basic(ctx.getBean(StrongerExcel.class));
            assertEquals(0, calls.get());
            ctx.getBean(ExcelDownloads.class).template(new MockHttpServletResponse(), "订单", Order.class);
            assertEquals(1, calls.get());
        });
    }

    @Test
    void compilesOncePerContextEvenUnderContention() {
        final int initial = Status.READS.get();
        for (int i = 1; i <= 2; i++) {
            mvc.run(ctx -> {
                final var excel = ctx.getBean(StrongerExcel.class);
                try (final var pool = Executors.newFixedThreadPool(4)) {
                    final var futures = IntStream.range(0, 8).mapToObj(index -> pool.submit(() ->
                            excel.writeTemplate(OutputStream.nullOutputStream(), Local.class))).toList();
                    for (final var future : futures) {
                        future.get();
                    }
                }
            });
            assertEquals(initial + i, Status.READS.get());
        }
    }
}
