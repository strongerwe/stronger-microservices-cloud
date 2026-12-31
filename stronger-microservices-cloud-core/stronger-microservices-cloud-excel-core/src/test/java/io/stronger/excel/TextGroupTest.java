package io.stronger.excel;

import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.exception.ExcelWriteException.Stage;
import io.stronger.excel.model.Dropdown;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.TextConversion;
import io.stronger.excel.model.TextGroup;
import io.stronger.excel.model.ValidationError;
import org.apache.poi.util.TempFile;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static io.stronger.excel.WorkbookSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证通用列组的坐标、资源所有权和两张工作表的清理故障
 *
 * <p>类型：class；源文件：TextGroupTest.java</p>
 * <p>创建时间：2026/12/31 17:51</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class TextGroupTest {

    @Test
    void preservesSparseCellsAndOnlyAssignsAfterAllConversionsPass() {
        final var reads = new AtomicInteger();
        final var writes = new AtomicInteger();
        final var group = new TextGroup(List.of("编码", "展示"), code -> Arrays.asList(code, "ok"),
                cells -> "ok".equals(cells.get(1)) ? new TextConversion(cells.getFirst(), null)
                        : new TextConversion(null, new ValidationError("展示", "TEXT", "展示错误")), null);
        final var schema = ExcelSchema.bean("订单", Order::new)
                .integer("数量", r -> r.quantity, (r, v) -> r.quantity = v)
                .textGroup(group, r -> {
                    reads.incrementAndGet();
                    return r.id;
                }, (r, v) -> {
                    writes.incrementAndGet();
                    r.id = v;
                }).bool("可用", r -> r.active, (r, v) -> r.active = v).build();
        final var out = new Output();
        ExcelIO.write(out, schema, List.of(new Order(null, null, true), new Order("01", 3, false)).iterator());
        final var in = new Input(out.toByteArray());
        final var report = ExcelIO.read(in, schema, ReadOptions.defaults(), (r, n) -> null, batch -> {
            final var first = batch.rows().getFirst().value();
            assertNull(first.quantity);
            assertNull(first.id);
            assertTrue(first.active);
            assertEquals("01", batch.rows().getLast().value().id);
        });
        assertFalse(in.closed);
        assertFalse(out.closed);
        assertEquals(2, report.acknowledgedRows());
        assertEquals(2, reads.get());
        assertEquals(2, writes.get());
        final Object[] values = {1, "01", null, true};
        assertEquals(3, schema.columnNumber(schema.convert(values).column()));
        assertEquals(2, writes.get());
        assertThrows(IllegalArgumentException.class, () -> new TextConversion("x",
                new ValidationError("展示", "TEXT", "展示错误")));
        assertThrows(IllegalArgumentException.class, () -> new TextGroup(List.of("a", "b", "c"),
                group.encode(), group.decode(), null));
    }

    @Test
    void reportsOutputFailureAndCleanupSeparatelyAndTogether() throws IOException {
        for (final boolean brokenOutput : List.of(true, false)) {
            for (final boolean brokenCleanup : List.of(true, false)) {
                exerciseCleanup(brokenOutput, brokenCleanup);
            }
        }
    }

    private static void exerciseCleanup(final boolean brokenOutput, final boolean brokenCleanup) throws IOException {
        final var options = new Dropdown("id", List.of("001", "002"));
        final var group = new TextGroup(List.of("编号"), Collections::singletonList,
                values -> new TextConversion(values.getFirst(), null), options);
        final var schema = ExcelSchema.bean("订单", Order::new)
                .textGroup(group, r -> r.id, (r, v) -> r.id = v).build();
        final var book = new SXSSFWorkbook(100) {
            private Path held;

            @Override
            public SXSSFSheet createSheet(final String name) {
                final var sheet = super.createSheet(name);
                if (brokenCleanup && "_stronger_options".equals(name)) {
                    try {
                        held = TempFile.createTempDirectory("held-options-").toPath();
                        Files.createFile(held.resolve("busy"));
                    } catch (final IOException cause) {
                        throw new UncheckedIOException(cause);
                    }
                }
                return sheet;
            }
        };
        final var failure = new IOException("中断");
        final var output = new OutputStream() {
            private boolean closed;

            @Override
            public void write(final int value) throws IOException {
                if (brokenOutput) {
                    throw new IOException(failure);
                }
            }

            @Override
            public void close() {
                closed = true;
            }
        };
        final var closed = new AtomicInteger();
        try (final var stream = Stream.of(new Order("001", 1, true)).onClose(closed::incrementAndGet)) {
            final var writer = new ExcelWriter<>(schema);
            if (!brokenOutput && !brokenCleanup) {
                writer.write(output, stream.iterator(), () -> book);
            } else {
                final var error = assertThrows(ExcelWriteException.class,
                        () -> writer.write(output, stream.iterator(), () -> book));
                assertEquals(1, error.processedRows());
                assertEquals(brokenOutput ? Stage.WRITE : Stage.CLEANUP, error.stage());
                if (brokenOutput) {
                    Throwable first = error.getCause();
                    while (first.getCause() != null) {
                        first = first.getCause();
                    }
                    assertSame(failure, first);
                    if (brokenCleanup) {
                        assertTrue(Arrays.stream(error.getCause().getSuppressed())
                                .anyMatch(DirectoryNotEmptyException.class::isInstance));
                    }
                } else {
                    assertInstanceOf(DirectoryNotEmptyException.class, error.getCause());
                }
            }
            assertFalse(output.closed);
            assertEquals(0, closed.get());
        } finally {
            if (book.held != null) {
                Files.deleteIfExists(book.held.resolve("busy"));
                Files.deleteIfExists(book.held);
            }
        }
        assertEquals(1, closed.get());
    }
}
