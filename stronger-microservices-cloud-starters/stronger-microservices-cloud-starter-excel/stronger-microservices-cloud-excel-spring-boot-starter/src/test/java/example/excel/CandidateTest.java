package example.excel;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelSheet;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static example.excel.Samples.*;
import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;
import static io.stronger.excel.spring.annotation.ExcelDictMode.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证业务候选的授权隔离、调用次数、限额和准备失败
 *
 * <p>类型：class；源文件：CandidateTest.java</p>
 * <p>创建时间：2026/12/31 22:23</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public class CandidateTest {

    @Test
    void snapshotsPerOperationAcrossConcurrentTenants() throws Exception {
        final var first = new CountDownLatch(1);
        final var second = new CountDownLatch(1);
        final var calls = new AtomicInteger();
        final var channels = new ArrayList<>(CHANNELS);
        final var excel = excel(types -> {
            assertEquals(Set.of("channel", "area"), types);
            assertThrows(UnsupportedOperationException.class, types::clear);
            calls.incrementAndGet();
            final boolean english = Thread.currentThread().getName().equals("tenant-B");
            return Map.of("channel", english ? List.of(new DictOption("02", "Store")) : channels,
                    "area", List.of(new DictOption("a", english ? "North" : "北区")));
        });
        final var order = new Mixed();
        order.setArea("a");
        order.setChannel("02");
        order.setOther("02");
        order.setStatus("01");
        excel.writeTemplate(OutputStream.nullOutputStream(), Mixed.class);
        final var data = write(excel, Mixed.class, List.of(order, order, order));
        try (final var pool = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("tenant-B").factory())) {
            final var other = pool.submit(() -> {
                assertTrue(first.await(10, TimeUnit.SECONDS));
                try {
                    final var bytes = write(excel, Mixed.class, List.of(order));
                    final var read = excel.read(new ByteArrayInputStream(bytes), Mixed.class,
                            (v, n) -> null, batch -> assertEquals("02", batch.rows().getFirst().value().getChannel()));
                    assertEquals(1, read.acknowledgedRows());
                    return bytes;
                } finally {
                    second.countDown();
                }
            });
            final var report = excel.read(new ByteArrayInputStream(data), Mixed.class, new ReadOptions(1, 3, 1),
                    (v, n) -> null, batch -> {
                        assertEquals("02", batch.rows().getFirst().value().getOther());
                        if (batch.number() == 1) {
                            channels.clear();
                            first.countDown();
                            assertTrue(assertDoesNotThrow(() -> second.await(10, TimeUnit.SECONDS)));
                        }
                    });
            assertEquals(3, report.acknowledgedBatches());
            channels.add(new DictOption("02", "新门店"));
            for (final var old : List.of(data, other.get())) {
                final var changed = excel.read(new ByteArrayInputStream(old), Mixed.class,
                        (v, n) -> fail(), batch -> fail());
                assertEquals("DICT_CHOICE_INVALID", changed.errors().getFirst().error().code());
            }
            assertEquals(7, calls.get());
        }
    }

    @Test
    void rejectsBeforeReadingOrFetching() {
        reject(types -> Map.of(), MISSING_TYPE);
        reject(types -> Map.of("channel", CHANNELS, "unexpected", CHANNELS), EXTRA_TYPE);
        reject(types -> Map.of("channel", List.of(new DictOption(" ", "a"))), INVALID_OPTION);
        reject(types -> Map.of("channel", List.of(new DictOption("B] [C", "A"),
                new DictOption("C", "A [B]"))), CHOICE_COLLISION);
        reject(types -> { throw new IllegalStateException("timeout"); }, LOAD_FAILED);
        reject(types -> Map.of("channel", options(1001)), TYPE_LIMIT);
        final var data = write(excel(OPTIONS), Order.class, List.of(order(0)));
        final var empty = excel(types -> Map.of("channel", List.of()));
        assertEquals(EMPTY_CHOICE, assertThrows(ExcelDictException.class,
                () -> empty.writeTemplate(OutputStream.nullOutputStream(), Order.class)).reason());
        assertEquals("DICT_CHOICE_INVALID", empty.read(new ByteArrayInputStream(data), Order.class,
                (v, n) -> fail(), batch -> fail()).errors().getFirst().error().code());
    }

    private static void reject(final ExcelDictOptionsProvider source, final ExcelDictException.Reason reason) {
        final var count = new AtomicInteger();
        final var excel = excel(types -> {
            count.incrementAndGet();
            return source.loadOptions(types);
        });
        final var input = new ByteArrayInputStream(new byte[30]);
        final var output = new ByteArrayOutputStream();
        assertEquals(reason, assertThrows(ExcelDictException.class,
                () -> excel.read(input, Order.class, (r, n) -> fail(), batch -> fail())).reason());
        final var rows = List.of(order(0)).iterator();
        assertEquals(reason, assertThrows(ExcelDictException.class,
                () -> excel.write(output, Order.class, rows)).reason());
        assertEquals(2, count.get());
        assertEquals(30, input.available());
        assertTrue(rows.hasNext());
        assertEquals(0, output.size());
    }

    private static List<DictOption> options(final int count) {
        return IntStream.range(0, count).mapToObj(i -> new DictOption("0" + i, "标签" + i)).toList();
    }

    @Test
    void countsSystemAndBusinessOnlyOnce() {
        final var all = options(1000);
        final var groups = new HashMap<String, List<DictOption>>();
        IntStream.range(0, 10).forEach(i -> groups.put("type" + i, all));
        final var excel = excel(types -> groups);
        groups.put("type0", all.subList(0, 999));
        excel.writeTemplate(OutputStream.nullOutputStream(), Full.class);
        groups.put("type0", all);
        assertEquals(TOTAL_LIMIT, assertThrows(ExcelDictException.class,
                () -> excel.writeTemplate(OutputStream.nullOutputStream(), Full.class)).reason());
    }

    /**
     * 订单表的Full列映射
     *
     * <p>类型：class；源文件：CandidateTest.java</p>
     * <p>创建时间：2026/12/31 22:23</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Full {
        @ExcelColumn(value = "字段0", order = 1)
        @ExcelDict(type = "type0", mode = LABEL)
        private String v0;

        @ExcelColumn(value = "字段1", order = 2)
        @ExcelDict(type = "type1", mode = LABEL)
        private String v1;

        @ExcelColumn(value = "字段2", order = 3)
        @ExcelDict(type = "type2", mode = LABEL)
        private String v2;

        @ExcelColumn(value = "字段3", order = 4)
        @ExcelDict(type = "type3", mode = LABEL)
        private String v3;

        @ExcelColumn(value = "字段4", order = 5)
        @ExcelDict(type = "type4", mode = LABEL)
        private String v4;

        @ExcelColumn(value = "字段5", order = 6)
        @ExcelDict(type = "type5", mode = LABEL)
        private String v5;

        @ExcelColumn(value = "字段6", order = 7)
        @ExcelDict(type = "type6", mode = LABEL)
        private String v6;

        @ExcelColumn(value = "字段7", order = 8)
        @ExcelDict(type = "type7", mode = LABEL)
        private String v7;

        @ExcelColumn(value = "字段8", order = 9)
        @ExcelDict(type = "type8", mode = LABEL)
        private String v8;

        @ExcelColumn(value = "字段9", order = 10)
        @ExcelDict(type = "type9", mode = LABEL)
        private String v9;

        @ExcelColumn(value = "字段10", order = 11)
        @ExcelDict(type = "type0", mode = LABEL)
        private String v10;

        @ExcelColumn(value = "状态", order = 12)
        @ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = Status.class)
        private String status;

        public String getV0() {
            return v0;
        }

        public void setV0(final String v0) {
            this.v0 = v0;
        }

        public String getV1() {
            return v1;
        }

        public void setV1(final String v1) {
            this.v1 = v1;
        }

        public String getV2() {
            return v2;
        }

        public void setV2(final String v2) {
            this.v2 = v2;
        }

        public String getV3() {
            return v3;
        }

        public void setV3(final String v3) {
            this.v3 = v3;
        }

        public String getV4() {
            return v4;
        }

        public void setV4(final String v4) {
            this.v4 = v4;
        }

        public String getV5() {
            return v5;
        }

        public void setV5(final String v5) {
            this.v5 = v5;
        }

        public String getV6() {
            return v6;
        }

        public void setV6(final String v6) {
            this.v6 = v6;
        }

        public String getV7() {
            return v7;
        }

        public void setV7(final String v7) {
            this.v7 = v7;
        }

        public String getV8() {
            return v8;
        }

        public void setV8(final String v8) {
            this.v8 = v8;
        }

        public String getV9() {
            return v9;
        }

        public void setV9(final String v9) {
            this.v9 = v9;
        }

        public String getV10() {
            return v10;
        }

        public void setV10(final String v10) {
            this.v10 = v10;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(final String status) {
            this.status = status;
        }
    }
}
