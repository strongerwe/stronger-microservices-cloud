package io.stronger.excel;

import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.exception.ExcelWriteException.Stage;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.util.TempFile;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static io.stronger.excel.WorkbookSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 独立回读数据类型并验证输出中断和叠加清理异常
 *
 * <p>类型：class；源文件：ExcelWriteTest.java</p>
 * <p>创建时间：2026/12/31 16:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelWriteTest {

    @Test
    void writesHeaderEvenWhenThereAreNoRows() throws IOException {
        final var out = new Output();
        ExcelIO.write(out, ORDERS, List.<Order>of().iterator());
        assertFalse(out.closed);
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals(1, book.getNumberOfSheets());
            final var sheet = book.getSheet("订单");
            assertEquals(1, sheet.getPhysicalNumberOfRows());
            assertEquals("数量", sheet.getRow(0).getCell(1).getStringCellValue());
        }
    }

    @Test
    void writesTypedCellsAndLiteralText() throws IOException {
        final var out = new Output();
        ExcelIO.write(out, ORDERS, List.of(new Order("001", Integer.MIN_VALUE, false),
                new Order("=1+1", Integer.MAX_VALUE, true), new Order("末行", null, false)).iterator());
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            final var sheet = book.getSheetAt(0);
            assertEquals(4, sheet.getPhysicalNumberOfRows());
            assertEquals("001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals(CellType.STRING, sheet.getRow(2).getCell(0).getCellType());
            assertEquals("=1+1", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals(Integer.MIN_VALUE, sheet.getRow(1).getCell(1).getNumericCellValue());
            assertEquals(Integer.MAX_VALUE, sheet.getRow(2).getCell(1).getNumericCellValue());
            assertFalse(sheet.getRow(1).getCell(2).getBooleanCellValue());
            assertNull(sheet.getRow(3).getCell(1));
        }
    }

    @Test
    void stopsAtFirstGetterFailureAndRetainsCallerOwnership() {
        final var fetched = new AtomicInteger();
        final var closed = new AtomicInteger();
        final var failure = new IllegalArgumentException("private-value");
        final var schema = ExcelSchema.bean("订单", Order::new)
                .text("订单号", row -> {
                    if (fetched.get() == 2) {
                        throw failure;
                    }
                    return row.id;
                }, (row, id) -> row.id = id).build();
        final var out = new Output();
        try (final var orders = Stream.generate(() -> new Order("a", 1, false))
                .limit(4).peek(order -> fetched.incrementAndGet()).onClose(closed::incrementAndGet)) {
            final var error = assertThrows(ExcelWriteException.class,
                    () -> ExcelIO.write(out, schema, orders.iterator()));
            assertEquals(Stage.CONVERT, error.stage());
            assertEquals(1, error.processedRows());
            assertEquals(2, fetched.get());
            assertSame(failure, error.getCause());
            assertFalse(error.getMessage().contains("private-value"));
            assertFalse(out.closed);
            assertEquals(0, closed.get());
        }
        assertEquals(1, closed.get());
    }

    @Test
    void stopsOnBrokenOutput() {
        final var cause = new IOException("写入中断");
        final var out = new OutputStream() {
            private int count;
            private boolean closed;

            @Override
            public void write(final int value) throws IOException {
                if (count++ >= 64) {
                    throw new IOException(cause);
                }
            }

            @Override
            public void close() {
                closed = true;
            }
        };
        final var error = assertThrows(ExcelWriteException.class, () ->
                ExcelIO.write(out, ORDERS, List.of(new Order("a", 1, false)).iterator()));
        assertEquals(Stage.WRITE, error.stage());
        assertEquals(1, error.processedRows());
        assertFalse(out.closed);
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertSame(cause, root);
    }

    @Test
    void preservesFetchFailureAndSuppressedCleanupFailure() {
        final var failure = new IllegalStateException("来源不可用");
        final var cleanup = new IOException("关闭失败");
        final var writer = new ExcelWriter<>(ORDERS);
        final var iterator = Stream.<Order>generate(() -> { throw failure; }).iterator();
        final var error = assertThrows(ExcelWriteException.class, () ->
                writer.write(new Output(), iterator, () -> failingClose(cleanup)));
        assertEquals(Stage.FETCH, error.stage());
        assertSame(failure, error.getCause());
        assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed());
        assertEquals(0, error.processedRows());
    }

    @Test
    void cleanupFailureAlonePreventsSuccess() {
        final var cleanup = new IOException("关闭失败");
        final var error = assertThrows(ExcelWriteException.class, () ->
                new ExcelWriter<>(ORDERS).write(new Output(), List.<Order>of().iterator(),
                        () -> failingClose(cleanup)));
        assertEquals(Stage.CLEANUP, error.stage());
        assertSame(cleanup, error.getCause());
    }

    private static SXSSFWorkbook failingClose(final IOException cleanup) {
        return new SXSSFWorkbook(100) {
            @Override
            public void close() throws IOException {
                super.close();
                throw cleanup;
            }
        };
    }

    @Test
    void preservesFinalizationFailureEvenWhenCloseFails() {
        final var failure = new IOException("工作簿收尾失败");
        final var cleanup = new IOException("工作簿关闭失败");
        final var out = new Output();
        final var error = assertThrows(ExcelWriteException.class, () ->
                new ExcelWriter<>(ORDERS).write(out, List.of(new Order("a", 0, false)).iterator(),
                        () -> new SXSSFWorkbook(100) {
                            @Override
                            public void writeAvoidingTempFiles(final OutputStream stream) throws IOException {
                                throw failure;
                            }

                            @Override
                            public void close() throws IOException {
                                super.close();
                                throw cleanup;
                            }
                        }));
        assertEquals(Stage.WRITE, error.stage());
        assertEquals(1, error.processedRows());
        assertSame(failure, error.getCause());
        assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed());
        assertFalse(out.closed);
    }

    @Test
    void reportsAnUndeletableTemporaryDirectory() throws IOException {
        final var book = new SXSSFWorkbook(100) {
            private Path directory;

            @Override
            public SXSSFSheet createSheet(final String name) {
                try {
                    directory = TempFile.createTempDirectory("sheet-test-").toPath();
                    Files.createFile(directory.resolve("held"));
                } catch (final IOException cause) {
                    throw new UncheckedIOException(cause);
                }
                return super.createSheet(name);
            }
        };
        try {
            final var error = assertThrows(ExcelWriteException.class, () ->
                    new ExcelWriter<>(ORDERS).write(new Output(), List.<Order>of().iterator(), () -> book));
            assertEquals(Stage.CLEANUP, error.stage());
            assertInstanceOf(DirectoryNotEmptyException.class, error.getCause());
        } finally {
            if (book.directory != null) {
                Files.deleteIfExists(book.directory.resolve("held"));
                Files.deleteIfExists(book.directory);
            }
        }
    }

    @Test
    void preservesTemporaryStorageFailureBeforeFetchingRows() {
        final var cause = new IOException("No space left on device");
        final var out = new Output();
        final var iterator = Stream.<Order>generate(() -> fail("临时文件创建失败后不得取数")).iterator();
        final var error = assertThrows(ExcelWriteException.class, () ->
                new ExcelWriter<>(ORDERS).write(out, iterator, () -> new SXSSFWorkbook(100) {
                    @Override
                    public SXSSFSheet createSheet(final String name) {
                        throw new UncheckedIOException(cause);
                    }
                }));
        assertEquals(Stage.WORKBOOK, error.stage());
        assertSame(cause, error.getCause().getCause());
        assertFalse(out.closed);
        assertEquals(0, out.size());
    }
}
