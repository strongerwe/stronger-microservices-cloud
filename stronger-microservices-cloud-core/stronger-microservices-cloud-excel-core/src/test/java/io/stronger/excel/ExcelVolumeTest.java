package io.stronger.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static io.stronger.excel.WorkbookSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证十万行的顺序、确认边界和超限取数行为
 *
 * <p>类型：class；源文件：ExcelVolumeTest.java</p>
 * <p>创建时间：2026/12/31 16:04</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelVolumeTest {

    private static final int LIMIT = 100_000;

    @Test
    void repeatedText(final @TempDir Path directory) throws IOException {
        roundTrip(directory, false);
    }

    @Test
    void distinctText(final @TempDir Path directory) throws IOException {
        roundTrip(directory, true);
    }

    private void roundTrip(final Path directory, final boolean distinct) throws IOException {
        final var path = directory.resolve("orders.xlsx");
        final long start = System.nanoTime();
        try (final var output = Files.newOutputStream(path)) {
            final var data = IntStream.rangeClosed(1, LIMIT)
                    .mapToObj(i -> new Order(id(i, distinct), i, i % 2 == 0));
            ExcelIO.write(output, ORDERS, data.iterator());
        }
        final long written = System.nanoTime();
        final var index = new AtomicInteger();
        try (final var input = Files.newInputStream(path)) {
            final var report = ExcelIO.read(input, ORDERS, ReadOptions.defaults(), (r, n) -> null, batch -> {
                assertEquals(1_000, batch.rows().size());
                for (final var row : batch.rows()) {
                    final int i = index.incrementAndGet();
                    assertEquals(i + 1, row.rowNumber());
                    assertEquals(id(i, distinct), row.value().id);
                    assertEquals(i, row.value().quantity);
                    assertEquals(i % 2 == 0, row.value().active);
                }
            });
            assertEquals(LIMIT, index.get());
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(100, report.acknowledgedBatches());
            assertEquals(LIMIT, report.acknowledgedRows());
            assertEquals(LIMIT + 1, report.lastAcknowledgedRow());
        }
        final long read = System.nanoTime();
        failThirdBatch(path);
        System.out.printf("distinct=%s bytes=%d writeMs=%d readMs=%d thirdFailureMs=%d%n",
                distinct, Files.size(path), (written - start) / 1_000_000, (read - written) / 1_000_000,
                (System.nanoTime() - read) / 1_000_000);
    }

    private String id(final int i, final boolean distinct) {
        return distinct ? "00" + i : "001";
    }

    private void failThirdBatch(final Path path) throws IOException {
        final var calls = new AtomicInteger();
        final var failure = new IllegalStateException("业务保存异常");
        try (final var input = Files.newInputStream(path)) {
            final var error = assertThrows(ExcelReadException.class, () ->
                    ExcelIO.read(input, ORDERS, ReadOptions.defaults(), (r, n) -> null, batch -> {
                        assertEquals(calls.incrementAndGet(), batch.number());
                        if (batch.number() == 3) {
                            throw failure;
                        }
                    }));
            assertSame(failure, error.getCause());
            assertEquals(ExcelReadException.Stage.CONSUME, error.stage());
            assertEquals(new ExcelReadException.BatchInfo(3, 2_002, 3_001, ExcelReadException.Delivery.UNKNOWN),
                    error.batch());
            assertEquals(3, calls.get());
            final var report = error.report();
            assertEquals(3_000, report.checkedRows());
            assertEquals(3_000, report.validRows());
            assertEquals(0, report.invalidRows());
            assertEquals(2, report.acknowledgedBatches());
            assertEquals(2_000, report.acknowledgedRows());
            assertEquals(2_001, report.lastAcknowledgedRow());
        }
    }

    @Test
    void checksForAnotherRowWithoutCallingNextPastLimit() {
        final var rows = new Iterator<Order>() {
            int calls;

            @Override
            public boolean hasNext() {
                return calls < LIMIT + 1;
            }

            @Override
            public Order next() {
                return new Order("001", ++calls, true);
            }
        };
        final var error = assertThrows(ExcelWriteException.class,
                () -> ExcelIO.write(OutputStream.nullOutputStream(), ORDERS, rows));
        assertEquals(ExcelWriteException.Stage.ROW_LIMIT, error.stage());
        assertEquals(LIMIT, error.processedRows());
        assertEquals(LIMIT, rows.calls);
    }
}
