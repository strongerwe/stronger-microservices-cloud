package io.stronger.excel.dict;

import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static io.stronger.excel.dict.DictSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证十万行混合订单的顺序、批次、候选读取次数和写出上限
 *
 * <p>类型：class；源文件：DictVolumeTest.java</p>
 * <p>创建时间：2026/12/31 17:52</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class DictVolumeTest {

    private static final ExcelDictSchema<Order> MIXED = base()
            .choice("状态", STATUS, r -> r.state, (r, v) -> r.state = v)
            .choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v)
            .label("原状态", STATUS, r -> r.state, (r, v) -> r.other = v)
            .pair("渠道码", "渠道名", CHANNEL, r -> r.code, (r, v) -> assertEquals(r.code, v))
            .build();

    private static Order order(final int number) {
        final var order = new Order("订单" + number, CHANNELS.get(number % CHANNELS.size()).code());
        order.state = number % 2 == 0 ? "01" : "1";
        return order;
    }

    @Test
    void roundTrip(final @TempDir Path directory) throws IOException {
        final var calls = new AtomicInteger();
        final var io = ExcelDictIO.using(types -> {
            calls.incrementAndGet();
            return Map.of("channel", CHANNELS);
        });
        final var path = directory.resolve("orders.xlsx");
        final long start = System.nanoTime();
        try (final var output = Files.newOutputStream(path)) {
            io.write(output, MIXED, IntStream.rangeClosed(1, 100_000).mapToObj(DictVolumeTest::order).iterator());
        }
        final long written = System.nanoTime();
        assertTrue(Files.size(path) <= 32 * 1024 * 1024);
        assertEquals(1, calls.get());
        final var index = new AtomicInteger();
        try (final var input = Files.newInputStream(path)) {
            final var report = io.read(input, MIXED, ReadOptions.defaults(), (r, n) -> null, batch -> {
                assertEquals(1_000, batch.rows().size());
                for (final var row : batch.rows()) {
                    final int i = index.incrementAndGet();
                    final var expected = order(i);
                    assertEquals(i + 1, row.rowNumber());
                    assertEquals(expected.id, row.value().id);
                    assertEquals(expected.state, row.value().state);
                    assertEquals(expected.state, row.value().other);
                    assertEquals(expected.code, row.value().code);
                }
            });
            assertEquals(100_000, index.get());
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(100, report.acknowledgedBatches());
            assertEquals(100_000, report.acknowledgedRows());
            assertEquals(100_001, report.lastAcknowledgedRow());
            assertEquals(2, calls.get());
        }
        System.out.printf("mixed bytes=%d writeMs=%d readMs=%d calls=%d%n", Files.size(path),
                (written - start) / 1_000_000, (System.nanoTime() - written) / 1_000_000, calls.get());
    }

    @Test
    void rejectsExtraRowAndLongCells() {
        final var error = assertThrows(ExcelWriteException.class, () -> IO.write(OutputStream.nullOutputStream(),
                MIXED, IntStream.rangeClosed(1, 100_001).mapToObj(DictVolumeTest::order).iterator()));
        assertEquals(ExcelWriteException.Stage.ROW_LIMIT, error.stage());
        assertEquals(100_000, error.processedRows());
        final var io = channels(List.of(new DictOption("a", "长".repeat(32_763))));
        final var saved = new ArrayList<Order>();
        assertEquals(1, read(io, CHOICE, write(io, CHOICE, new Order("1", "a")), saved).acknowledgedRows());
        final var tooLong = channels(List.of(new DictOption("a", "长".repeat(32_764))));
        assertEquals(ExcelWriteException.Stage.WORKBOOK, assertThrows(ExcelWriteException.class,
                () -> write(tooLong, CHOICE)).stage());
        assertEquals(ExcelWriteException.Stage.CONVERT, assertThrows(ExcelWriteException.class,
                () -> write(IO, CHOICE, new Order("长".repeat(32_768), "01"))).stage());
    }
}
