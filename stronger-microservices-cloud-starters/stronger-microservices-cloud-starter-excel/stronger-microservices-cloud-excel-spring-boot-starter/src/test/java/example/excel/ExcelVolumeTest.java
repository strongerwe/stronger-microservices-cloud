package example.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static example.excel.Samples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证十万行混合字典的顺序、容量边界和确认进度
 *
 * <p>类型：class；源文件：ExcelVolumeTest.java</p>
 * <p>创建时间：2026/12/31 22:26</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelVolumeTest {

    @Test
    void roundTrip(final @TempDir Path directory) throws IOException {
        final var calls = new AtomicInteger();
        final var excel = excel(types -> {
            calls.incrementAndGet();
            return OPTIONS.loadOptions(types);
        });
        final var path = directory.resolve("orders.xlsx");
        final long start = System.nanoTime();
        final var first = new AtomicLong();
        try (final var output = new FilterOutputStream(Files.newOutputStream(path)) {
            @Override
            public void write(final int value) throws IOException {
                out.write(value);
                first.compareAndSet(0, System.nanoTime());
            }

            @Override
            public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                out.write(bytes, offset, length);
                first.compareAndSet(0, System.nanoTime());
            }
        }) {
            excel.write(output, Order.class, IntStream.range(0, 100_000).mapToObj(Samples::order).iterator());
        }
        final long written = System.nanoTime();
        assertTrue(Files.size(path) <= 32 * 1024 * 1024);
        final var count = new AtomicInteger();
        try (final var input = Files.newInputStream(path)) {
            final var report = excel.read(input, Order.class, (v, n) -> null, batch -> {
                assertEquals(1000, batch.rows().size());
                for (final var row : batch.rows()) {
                    final int i = count.getAndIncrement();
                    assertEquals(i + 2, row.rowNumber());
                    assertEquals("00" + i, row.value().getId());
                    assertEquals(CHANNELS.get(i % 3).code(), row.value().getChannel());
                    assertEquals("01", row.value().getStatus());
                    assertEquals("02", row.value().getOriginal());
                    assertEquals(i, row.value().getQuantity());
                }
            });
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(100, report.acknowledgedBatches());
            assertEquals(100_000, report.acknowledgedRows());
            assertEquals(100_001, report.lastAcknowledgedRow());
        }
        assertEquals(100_000, count.get());
        assertEquals(2, calls.get());
        System.out.printf("mixed bytes=%d firstMs=%d writeMs=%d readMs=%d calls=%d%n", Files.size(path),
                (first.get() - start) / 1_000_000, (written - start) / 1_000_000,
                (System.nanoTime() - written) / 1_000_000, calls.get());
    }

    @Test
    void limits(final @TempDir Path directory) throws IOException {
        final var excel = excel(OPTIONS);
        final var fetched = new AtomicInteger();
        // Stream 的迭代器会在 hasNext 内预取，直接统计写入器发出的 next 调用。
        final var items = new Iterator<Order>() {
            @Override
            public boolean hasNext() {
                return fetched.get() < 100_001;
            }

            @Override
            public Order next() {
                return order(fetched.incrementAndGet());
            }
        };
        final var limit = assertThrows(ExcelWriteException.class, () ->
                excel.write(OutputStream.nullOutputStream(), Order.class, items));
        assertEquals(ExcelWriteException.Stage.ROW_LIMIT, limit.stage());
        assertEquals(100_000, fetched.get());
        final var huge = directory.resolve("huge.xlsx");
        try (final var channel = Files.newByteChannel(huge, java.nio.file.StandardOpenOption.WRITE,
                java.nio.file.StandardOpenOption.CREATE_NEW)) {
            channel.position(32L * 1024 * 1024);
            channel.write(java.nio.ByteBuffer.wrap(new byte[1]));
        }
        try (final var stream = Files.newInputStream(huge)) {
            final var error = assertThrows(ExcelReadException.class, () -> excel.read(stream, Order.class,
                    (v, n) -> fail(), batch -> fail()));
            assertEquals(ExcelReadException.Stage.INPUT_LIMIT, error.stage());
        }
        final var sparse = edit(write(excel, Order.class, List.of(order(0))), book ->
                book.getSheetAt(0).createRow(100_001).createCell(0).setCellValue("超限"));
        assertEquals(ReadReport.Reason.ROW_LIMIT, excel.read(new ByteArrayInputStream(sparse), Order.class,
                (v, n) -> null, batch -> fail()).reason());
        final var rows = write(excel, Order.class, IntStream.range(0, 101).mapToObj(Samples::order).toList());
        final var errors = excel.read(new ByteArrayInputStream(rows), Order.class,
                (v, n) -> new ValidationError("订单号", "INVALID", "无效"), batch -> fail());
        assertEquals(ReadReport.Reason.ERROR_LIMIT, errors.reason());
        assertEquals(100, errors.invalidRows());
    }
}
