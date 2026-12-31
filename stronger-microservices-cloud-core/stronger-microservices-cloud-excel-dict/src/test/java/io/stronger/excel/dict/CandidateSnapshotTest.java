package io.stronger.excel.dict;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.exception.ExcelDictException.Reason;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.stronger.excel.dict.DictSamples.*;
import static io.stronger.excel.dict.DictSource.business;
import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证每次操作的授权范围、候选隔离、数量上限和准备失败边界
 *
 * <p>类型：class；源文件：CandidateSnapshotTest.java</p>
 * <p>创建时间：2026/12/31 17:48</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class CandidateSnapshotTest {

    @Test
    void requestsEachBusinessTypeOnceAndFreezesTheResultUntilNextOperation() {
        final var schema = base().choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v)
                .pair("编码", "名称", business("channel"), r -> r.code, (r, v) -> r.other = v)
                .label("地区", business("region"), r -> "a", (r, v) -> assertEquals("a", v))
                .choice("状态", STATUS, r -> "01", (r, v) -> assertEquals("01", v)).build();
        final var channels = new ArrayList<>(CHANNELS);
        final var calls = new AtomicInteger();
        final var io = ExcelDictIO.using(types -> {
            assertEquals(List.of("channel", "region"), List.copyOf(types));
            assertThrows(UnsupportedOperationException.class, types::clear);
            calls.incrementAndGet();
            return Map.of("channel", channels, "region", List.of(new DictOption("a", "北区")));
        });
        write(io, schema);
        assertEquals(1, calls.get());
        final var order = new Order("a", "02");
        final var out = new ByteArrayOutputStream();
        io.write(out, schema, IntStream.range(0, 2_001).mapToObj(i -> {
            if (i == 1_000) {
                channels.clear();
            }
            return order;
        }).iterator());
        assertEquals(2, calls.get());
        channels.addAll(CHANNELS);
        final var result = io.read(new ByteArrayInputStream(out.toByteArray()), schema, ReadOptions.defaults(),
                (r, n) -> null, batch -> {
                    assertTrue(batch.rows().stream().allMatch(row -> "02".equals(row.value().other)));
                    if (batch.number() == 1) {
                        channels.clear();
                        channels.add(new DictOption("02", "改名"));
                        channels.add(new DictOption("04", "新增"));
                    }
                });
        assertEquals(3, result.acknowledgedBatches());
        assertEquals(3, calls.get());
        final var saved = new ArrayList<Order>();
        assertEquals("DICT_CHOICE_INVALID", read(io, schema, out.toByteArray(), saved)
                .errors().getFirst().error().code());
        assertEquals(4, calls.get());
        final var current = write(io, schema, order, new Order("b", "04"));
        assertEquals(2, read(io, schema, current, saved).acknowledgedRows());
        assertEquals("04", saved.getLast().code);
        assertThrows(ExcelWriteException.class,
                () -> write(io, schema, new Order("a", "01")));
        assertEquals(7, calls.get());
    }

    @Test
    void isolatesConcurrentTenantsAndLanguagesUsingTheSameSchemaAndEntryPoint() throws Exception {
        final var tenant = new ThreadLocal<String>();
        final var barrier = new CyclicBarrier(2);
        final var io = ExcelDictIO.using(types -> {
            final String code = tenant.get();
            try {
                barrier.await(5, TimeUnit.SECONDS);
            } catch (final Exception failure) {
                throw new IllegalStateException(failure);
            }
            return Map.of("channel", List.of(new DictOption(code, "A".equals(code) ? "门店" : "Store")));
        });
        try (final var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            final var tasks = List.of("A", "B").stream().map(code -> pool.submit(() -> {
                tenant.set(code);
                try {
                    final var data = write(io, CHOICE, new Order("1", code));
                    final var saved = new ArrayList<Order>();
                    assertEquals(1, read(io, CHOICE, data, saved).acknowledgedRows());
                    assertEquals(code, saved.getFirst().code);
                    tenant.set("A".equals(code) ? "B" : "A");
                    assertEquals(1, read(io, CHOICE, data, saved).invalidRows());
                } finally {
                    tenant.remove();
                }
            })).toList();
            for (final var task : tasks) {
                task.get(20, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void failsBeforeTouchingInputOutputOrRows() {
        reject(ExcelDictIO.local(), CHOICE, MISSING_PROVIDER);
        reject(ExcelDictIO.using(types -> null), CHOICE, INVALID_RESPONSE);
        reject(ExcelDictIO.using(types -> Map.of()), CHOICE, MISSING_TYPE);
        reject(ExcelDictIO.using(types -> Map.of("channel", CHANNELS, "other", CHANNELS)), CHOICE, EXTRA_TYPE);
        reject(ExcelDictIO.using(types -> Collections.singletonMap("channel", null)), CHOICE, INVALID_RESPONSE);
        reject(channels(Arrays.asList(CHANNELS.getFirst(), null)), CHOICE, INVALID_OPTION);
        for (final var item : List.of(new DictOption(" ", "a"), new DictOption("x", " "),
                new DictOption(null, "a"), new DictOption("x", null))) {
            reject(channels(List.of(item)), CHOICE, INVALID_OPTION);
        }
        reject(channels(List.of(new DictOption("a", "1"), new DictOption("a", "2"))), CHOICE, DUPLICATE_CODE);
        final var calls = new AtomicInteger();
        final var cause = new IllegalStateException("private timeout");
        final var error = reject(ExcelDictIO.using(types -> {
            calls.incrementAndGet();
            throw cause;
        }), CHOICE, LOAD_FAILED);
        assertSame(cause, error.getCause());
        assertFalse(error.getMessage().contains("private"));
        assertEquals(2, calls.get());
    }

    @Test
    void enforcesInclusiveLimitsAcrossDistinctTypesIncludingSystemOptions() {
        final var options = IntStream.range(0, 1_001).mapToObj(i -> new DictOption("0" + i, "值" + i)).toList();
        final var thousand = options.subList(0, 1_000);
        final var order = new Order("1", "01");
        final var io = channels(thousand);
        assertEquals(1, read(io, CHOICE, write(io, CHOICE, order), new ArrayList<>()).acknowledgedRows());
        reject(channels(options), CHOICE, TYPE_LIMIT);

        final var builder = base().choice("状态", STATUS, r -> "1", (r, v) -> r.state = v)
                .pair("编码", "展示", business("b0"), r -> r.code, (r, v) -> r.other = v);
        final var groups = new HashMap<String, List<DictOption>>();
        for (int n = 0; n < 10; n++) {
            builder.label("类型" + n, business("b" + n), r -> r.code, (r, v) -> r.code = v);
            groups.put("b" + n, thousand);
        }
        final var schema = builder.build();
        groups.put("b9", options.subList(0, 998));
        final var all = ExcelDictIO.using(types -> groups);
        assertEquals(1, read(all, schema, write(all, schema, order), new ArrayList<>()).acknowledgedRows());
        groups.put("b9", options.subList(0, 999));
        reject(all, schema, TOTAL_LIMIT);
    }

    private static ExcelDictException reject(final ExcelDictIO io, final ExcelDictSchema<Order> schema,
                                             final Reason expected) {
        final var input = new ByteArrayInputStream(new byte[]{1});
        final var output = new ByteArrayOutputStream();
        final var iterator = Stream.<Order>generate(() -> fail("不应探测迭代器")).iterator();
        final var read = assertThrows(ExcelDictException.class, () -> io.read(input, schema, ReadOptions.defaults(),
                (r, n) -> fail(), batch -> fail()));
        final var write = assertThrows(ExcelDictException.class, () -> io.write(output, schema, iterator));
        assertEquals(expected, read.reason());
        assertEquals(expected, write.reason());
        assertEquals(1, input.available());
        assertEquals(0, output.size());
        return write;
    }
}
