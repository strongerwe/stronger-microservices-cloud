package io.stronger.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelReadException.Stage;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static io.stronger.excel.WorkbookSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 用独立 XLSX 样本验证模板、坐标、限额和坏批停止行为
 *
 * <p>类型：class；源文件：ExcelReadTest.java</p>
 * <p>创建时间：2026/12/31 15:59</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelReadTest {

    @Test
    void refusesWrongTemplateBeforeDelivery() throws IOException {
        final var batches = new ArrayList<ExcelBatch<Order>>();
        for (final var edit : List.<Consumer<XSSFWorkbook>>of(
                b -> b.setSheetName(0, "错表"), b -> b.createSheet("附表"),
                b -> b.getSheetAt(0).removeRow(b.getSheetAt(0).getRow(0)),
                b -> b.getSheetAt(0).getRow(0).getCell(1).setBlank(),
                b -> b.getSheetAt(0).getRow(0).getCell(1).setCellValue("订单号"),
                b -> b.getSheetAt(0).getRow(0).createCell(3).setCellValue("多列"),
                b -> {
                    final var header = b.getSheetAt(0).getRow(0);
                    header.getCell(0).setCellValue("数量");
                    header.getCell(1).setCellValue("订单号");
                })) {
            final var input = workbook(edit, row("a", 1));
            final var error = assertThrows(ExcelReadException.class,
                    () -> read(input, ReadOptions.defaults(), batches));
            assertEquals(Stage.FORMAT, error.stage());
            assertEquals(0, error.report().checkedRows());
        }
        for (final byte[] broken : List.of(new byte[0], new byte[]{80, 75, 3, 4, 0, 0})) {
            final var error = assertThrows(ExcelReadException.class,
                    () -> read(new Input(broken), ReadOptions.defaults(), batches));
            assertEquals(Stage.FORMAT, error.stage());
        }
        assertTrue(batches.isEmpty());
    }

    @Test
    void brokenXmlDoesNotCommitPendingRows() throws IOException {
        final var data = new ByteArrayOutputStream();
        try (final var source = new ZipInputStream(rows(row("a"), row("b"), row("c")));
             final var output = new ZipOutputStream(data)) {
            ZipEntry entry;
            while ((entry = source.getNextEntry()) != null) {
                output.putNextEntry(new ZipEntry(entry.getName()));
                if (entry.getName().equals("xl/worksheets/sheet1.xml")) {
                    final String xml = new String(source.readAllBytes(), StandardCharsets.UTF_8);
                    output.write(xml.substring(0, xml.indexOf("</sheetData>")).getBytes(StandardCharsets.UTF_8));
                } else {
                    source.transferTo(output);
                }
                output.closeEntry();
            }
        }
        final var batches = new ArrayList<ExcelBatch<Order>>();
        final var input = new Input(data.toByteArray());
        final var error = assertThrows(ExcelReadException.class,
                () -> read(input, new ReadOptions(2, 10, 5), batches));
        assertEquals(Stage.FORMAT, error.stage());
        assertEquals(3, error.report().validRows());
        assertEquals(2, error.report().acknowledgedRows());
        assertEquals(1, batches.size());
    }

    @Test
    void checksTheOriginalCellTypeAndNeverUsesCachedFormulaResults() throws IOException {
        final var input = workbook(book -> {
            final var formula = book.getSheetAt(0).getRow(6).createCell(1);
            formula.setCellFormula("1+1");
            book.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(formula);
        }, row(1, 0), row("b", 0.5), row("c", 2147483648L), row("d", -2147483649L),
                row("e", "42"), row(), row("g", null, 1));
        final var report = read(input, ReadOptions.defaults(), new ArrayList<>());
        assertEquals(ReadReport.Status.INVALID, report.status());
        assertEquals(7, report.invalidRows());
        assertEquals(List.of(1, 2, 2, 2, 2, 2, 3),
                report.errors().stream().map(ReadReport.RowError::columnNumber).toList());
        assertEquals(7, report.errors().get(5).rowNumber());
        assertEquals("FORMULA", report.errors().get(5).error().code());
        assertEquals(0, report.acknowledgedRows());
    }

    @Test
    void conversionAndRejectionShareOneBatchAndDoNotStealRowsFromTheNext() throws IOException {
        for (final int quantity : List.of(-1, 7)) {
            final var calls = new ArrayList<Integer>();
            final var saved = new ArrayList<ExcelBatch<Order>>();
            final var input = rows(row("a"), row("b"), row("c", "private-data", 3),
                    row("d", quantity), row("e"));
            final var report = ExcelIO.read(input, ORDERS, new ReadOptions(2, 6, 5), (order, number) -> {
                calls.add(number);
                return order.quantity != null && order.quantity < 0
                        ? new ValidationError("数量", "NEGATIVE", "数量不能为负") : null;
            }, saved::add);
            assertEquals(ReadReport.Reason.INVALID_ROWS, report.reason());
            assertEquals(List.of(2, 3, 5), calls);
            assertEquals(4, report.checkedRows());
            assertEquals(quantity < 0 ? 2 : 3, report.validRows());
            assertEquals(4 - report.validRows(), report.invalidRows());
            assertEquals(2, report.acknowledgedRows());
            assertEquals(1, saved.size());
            assertEquals(4, report.errors().getFirst().rowNumber());
            assertEquals(2, report.errors().getFirst().columnNumber());
            if (quantity < 0) {
                assertEquals(5, report.errors().getLast().rowNumber());
                assertEquals("NEGATIVE", report.errors().getLast().error().code());
            }
            assertFalse(report.toString().contains("private-data"));
            assertThrows(UnsupportedOperationException.class, () -> report.errors().clear());
        }
        final var tail = read(rows(row("a"), row("b"), row(3)), new ReadOptions(2, 6, 5), new ArrayList<>());
        assertEquals(ReadReport.Status.INVALID, tail.status());
        assertEquals(2, tail.acknowledgedRows());
    }

    @Test
    void countsSparsePhysicalRowsButNeverFlushesWhenStopped() throws IOException {
        final var options = new ReadOptions(2, 3, 4);
        final var exact = read(rows(row("a"), row("b"), row("c")), options, new ArrayList<>());
        assertEquals(ReadReport.Status.COMPLETED, exact.status());
        assertEquals(3, exact.acknowledgedRows());
        for (final var input : List.of(rows(row("a"), row("b"), row("c"), row("d")),
                rows(row("a"), row("b"), row("c"), row()),
                workbook(b -> b.getSheetAt(0).createRow(10).createCell(0).setCellValue("z"),
                        row("a"), row("b"), row("c")))) {
            final var report = read(input, options, new ArrayList<>());
            assertEquals(ReadReport.Reason.ROW_LIMIT, report.reason());
            assertEquals(3, report.checkedRows());
            assertEquals(2, report.acknowledgedRows());
        }
    }

    @Test
    void limitWinsOverRejectionAndBoundsDetails() throws IOException {
        final var calls = new AtomicInteger();
        final var input = rows(row("a"), row(2), row("c"));
        final var report = ExcelIO.read(input, ORDERS, new ReadOptions(2, 3, 2), (order, number) -> {
            calls.incrementAndGet();
            return new ValidationError("数量", "INVALID", "错".repeat(300));
        }, ignored -> fail());
        assertEquals(1, calls.get());
        assertEquals(ReadReport.Status.LIMIT_REACHED, report.status());
        assertEquals(ReadReport.Reason.ERROR_LIMIT, report.reason());
        assertEquals(2, report.errors().size());
        assertEquals(256, report.errors().getFirst().error().message().length());
    }

    @Test
    void rowLimitOverridesRejectionWithoutDroppingTheProblem() throws IOException {
        final var input = rows(row("a"), row("b"), row("c", "文本"), row("d"));
        final var report = ExcelIO.read(input, ORDERS, new ReadOptions(2, 3, 5),
                (order, number) -> null, batch -> assertEquals(1, batch.number()));
        assertEquals(ReadReport.Status.LIMIT_REACHED, report.status());
        assertEquals(ReadReport.Reason.ROW_LIMIT, report.reason());
        assertEquals(3, report.checkedRows());
        assertEquals(2, report.acknowledgedRows());
        assertEquals(1, report.invalidRows());
        assertEquals(4, report.errors().getFirst().rowNumber());
    }

    @Test
    void validatorExceptionIsNotARejection() throws IOException {
        final var failure = new IllegalStateException("private-value");
        final var input = rows(row("a"), row("b"), row("c"), row("d"));
        final var error = assertThrows(ExcelReadException.class, () ->
                ExcelIO.read(input, ORDERS, new ReadOptions(2, 4, 2), (value, number) -> {
                    if (number == 4) {
                        throw failure;
                    }
                    return null;
                }, batch -> assertEquals(1, batch.number())));
        assertSame(failure, error.getCause());
        assertFalse(error.getMessage().contains("private-value"));
        assertEquals(Stage.VALIDATE, error.stage());
        assertEquals(2, error.report().checkedRows());
        assertEquals(0, error.report().invalidRows());
        assertEquals(2, error.report().acknowledgedRows());
        assertEquals(4, error.batch().lastRow());
        assertEquals(ExcelReadException.Delivery.NOT_DELIVERED, error.batch().delivery());
        assertFalse(input.closed);
    }

    @Test
    void copyLimitIsIndependentOfTheWorkbookParser() {
        final int limit = 32 * 1024 * 1024;
        for (final int size : List.of(limit, limit + 1)) {
            final var input = new Input(new byte[size]);
            final var failure = assertThrows(ExcelReadException.class, () ->
                    ExcelIO.read(input, ORDERS, ReadOptions.defaults(), (row, n) -> fail(), batch -> fail()));
            // 边界上的全零文件应进入格式检查，多一个字节才是输入超限。
            assertEquals(size == limit ? Stage.FORMAT : Stage.INPUT_LIMIT, failure.stage());
            assertEquals(0, failure.report().acknowledgedRows());
            assertFalse(input.closed);
        }
        final var cause = new IOException("断流");
        final var broken = new InputStream() {
            private int remaining = 9_000;
            private boolean closed;

            @Override
            public int read() throws IOException {
                if (remaining-- > 0) {
                    return 0;
                }
                throw cause;
            }

            @Override
            public void close() {
                closed = true;
            }
        };
        final var failure = assertThrows(ExcelReadException.class, () ->
                ExcelIO.read(broken, ORDERS, ReadOptions.defaults(), (row, n) -> fail(), batch -> fail()));
        assertEquals(Stage.INPUT, failure.stage());
        assertSame(cause, failure.getCause());
        assertNull(failure.batch());
        assertFalse(broken.closed);
    }
}
