package io.stronger.dict;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证枚举注册约束、实例隔离与并发复用
 *
 * <p>类型：class；源文件：EnumDictProviderTest.java</p>
 * <p>创建时间：2026/12/30 19:10</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class EnumDictProviderTest {

    private static final String TYPE = "sys.order_status";

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "sys.", "sys.  ", "Sys.status", "sys", "system.status", " sys.status"})
    void rejectsInvalidSystemTypes(final String type) {
        assertThrows(IllegalArgumentException.class,
                () -> EnumDictProvider.builder().register(type, OrderStatus.class));
    }

    @Test
    void rejectsRepeatedTypesAndInvalidDefinitionsBeforeFirstLoad() {
        final var builder = EnumDictProvider.builder().register(TYPE, OrderStatus.class);
        assertThrows(IllegalArgumentException.class, () -> builder.register(TYPE, OrderStatus.class));
        assertThrows(IllegalArgumentException.class, () -> builder.register(TYPE, SameLabel.class));
        assertThrows(IllegalArgumentException.class, () -> EnumDictProvider.builder().register(TYPE, null));
        assertThrows(IllegalArgumentException.class, () -> EnumDictProvider.builder().register(TYPE, Empty.class));
        assertThrows(IllegalArgumentException.class, () -> EnumDictProvider.builder().register(TYPE, Duplicate.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    @Execution(ExecutionMode.SAME_THREAD)
    void rejectsMissingCodeOrLabel(final String value) {
        try {
            Invalid.code = value;
            Invalid.label = "有效";
            assertThrows(IllegalArgumentException.class,
                    () -> EnumDictProvider.builder().register(TYPE, Invalid.class));
            Invalid.code = "01";
            Invalid.label = value;
            assertThrows(IllegalArgumentException.class,
                    () -> EnumDictProvider.builder().register(TYPE, Invalid.class));
        } finally {
            Invalid.code = null;
            Invalid.label = null;
        }
    }

    @Test
    void keepsTypeIndexesSeparateAndDoesNotExposeBuilderChanges() {
        final var builder = EnumDictProvider.builder().register(TYPE, OrderStatus.class);
        final var first = builder.build();
        final var second = builder.register("sys.other", SameLabel.class).build();
        final var third = EnumDictProvider.builder().register(TYPE, SameLabel.class).build();
        final var paid = new DictKey(TYPE, "01");
        final var a = new DictKey("sys.other", "01");
        final var b = new DictKey("sys.other", "02");
        assertEquals(Map.of(paid, "已支付", a, "已完成", b, "已完成"), second.load(Set.of(paid, a, b)));
        assertEquals("已完成", third.load(Set.of(paid)).get(paid));
        assertEquals("已支付", first.load(Set.of(paid)).get(paid));
        assertThrows(DictLoadException.class, () -> first.load(Set.of(a)));
    }

    @Test
    void reusesLocalIndexAcrossConcurrentBatchesWithoutCallingGettersOrBusiness() throws Exception {
        final var system = EnumDictProvider.builder().register(TYPE, Counted.class).build();
        final int afterRegistration = Counted.calls.get();
        assertTrue(afterRegistration > 0);
        final var routed = new RoutingDictProvider(system, keys -> fail("纯系统批次不应访问业务源"));
        final var direct = new DictResolver(system);
        final var mixed = new DictResolver(routed);
        final var page = IntStream.range(0, 100)
                .mapToObj(i -> new DictKey(TYPE, List.of("0", "01", "1").get(i % 3))).toList();
        final var expected = Map.of(page.get(0), "待支付", page.get(1), "已支付", page.get(2), "已取消");
        try (final var pool = Executors.newFixedThreadPool(4)) {
            final var jobs = IntStream.range(0, 32)
                    .mapToObj(i -> pool.submit(() -> (i % 2 == 0 ? direct : mixed).resolve(page))).toList();
            for (final var job : jobs) {
                assertEquals(expected, job.get(5, TimeUnit.SECONDS));
            }
        }
        assertEquals(afterRegistration, Counted.calls.get());
    }

    /**
     * 统计注册与读取期间的枚举取值次数
     *
     * <p>类型：enum；源文件：EnumDictProviderTest.java</p>
     * <p>创建时间：2026/12/30 19:10</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private enum Counted implements DictEnum {
        PENDING(OrderStatus.PENDING), PAID(OrderStatus.PAID), CANCELLED(OrderStatus.CANCELLED);

        private static final AtomicInteger calls = new AtomicInteger();
        private final OrderStatus status;

        Counted(final OrderStatus status) {
            this.status = status;
        }

        @Override
        public String getCode() {
            calls.incrementAndGet();
            return status.getCode();
        }

        @Override
        public String getLabel() {
            calls.incrementAndGet();
            return status.getLabel();
        }
    }

    /**
     * 验证无常量的字典定义
     *
     * <p>类型：enum；源文件：EnumDictProviderTest.java</p>
     * <p>创建时间：2026/12/30 19:10</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private enum Empty implements DictEnum {
        ;
        @Override public String getCode() { return "01"; }
        @Override public String getLabel() { return "空"; }
    }

    /**
     * 验证同类型中编码和标签均相同的重复项
     *
     * <p>类型：enum；源文件：EnumDictProviderTest.java</p>
     * <p>创建时间：2026/12/30 19:10</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private enum Duplicate implements DictEnum {
        FIRST, SECOND;

        @Override public String getCode() { return "01"; }
        @Override public String getLabel() { return "重复"; }
    }

    /**
     * 验证空编码和空标签
     *
     * <p>类型：enum；源文件：EnumDictProviderTest.java</p>
     * <p>创建时间：2026/12/30 19:10</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private enum Invalid implements DictEnum {
        ITEM;

        private static String code;
        private static String label;

        @Override public String getCode() { return code; }
        @Override public String getLabel() { return label; }
    }

    /**
     * 验证同名的不同编码不会被合并
     *
     * <p>类型：enum；源文件：EnumDictProviderTest.java</p>
     * <p>创建时间：2026/12/30 19:10</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private enum SameLabel implements DictEnum {
        FIRST, SECOND;

        @Override public String getCode() { return this == FIRST ? "01" : "02"; }
        @Override public String getLabel() { return "已完成"; }
    }
}
