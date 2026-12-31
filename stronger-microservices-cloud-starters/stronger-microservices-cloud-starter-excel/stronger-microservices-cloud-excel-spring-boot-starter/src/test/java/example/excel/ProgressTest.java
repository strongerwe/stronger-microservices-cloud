package example.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelReadException.Delivery;
import io.stronger.excel.exception.ExcelReadException.Stage;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.spring.StrongerExcel;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static example.excel.Samples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 检查拒绝、限额、业务校验异常与第三批保存结果未知时的进度
 *
 * <p>类型：class；源文件：ProgressTest.java</p>
 * <p>创建时间：2026/12/31 22:24</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ProgressTest {

    private final StrongerExcel excel = excel(OPTIONS);

    @Test
    void distinguishesInvalidFromUnknown() throws IOException {
        final var data = write(excel, Order.class, IntStream.range(0, 3002).mapToObj(Samples::order).toList());
        final var bad = edit(data, book -> book.getSheetAt(0).getRow(2104).getCell(1).setCellValue("失效"));
        final var calls = new ArrayList<Integer>();
        final var invalid = excel.read(new ByteArrayInputStream(bad), Order.class,
                (v, n) -> null, batch -> calls.add(batch.number()));
        assertEquals(ReadReport.Status.INVALID, invalid.status());
        assertEquals(2105, invalid.errors().getFirst().rowNumber());
        assertEquals(2, invalid.errors().getFirst().columnNumber());
        assertEquals(2999, invalid.validRows());
        assertEquals(List.of(1, 2), calls);
        calls.clear();
        final var cause = new IllegalStateException("timeout");
        final var error = assertThrows(ExcelReadException.class, () -> excel.read(new ByteArrayInputStream(data),
                Order.class, (v, n) -> null, batch -> {
                    calls.add(batch.number());
                    if (batch.number() == 3) {
                        throw cause;
                    }
                }));
        assertSame(cause, error.getCause());
        assertEquals(Stage.CONSUME, error.stage());
        assertEquals(new ExcelReadException.BatchInfo(3, 2002, 3001, Delivery.UNKNOWN), error.batch());
        assertEquals(List.of(1, 2, 3), calls);
        assertEquals(3000, error.report().validRows());
        for (final var report : List.of(invalid, error.report())) {
            assertEquals(3000, report.checkedRows());
            assertEquals(2000, report.acknowledgedRows());
            assertEquals(2001, report.lastAcknowledgedRow());
        }
    }

    @Test
    void tailAndLimits() throws IOException {
        final var data = edit(write(excel, Order.class, List.of(order(1), order(2), order(3))),
                b -> b.getSheetAt(0).getRow(3).getCell(1).setCellValue("失效"));
        final var tail = excel.read(new ByteArrayInputStream(data), Order.class,
                new ReadOptions(2, 4, 2), (v, n) -> null, batch -> assertEquals(1, batch.number()));
        assertEquals(2, tail.acknowledgedRows());
        assertEquals(ReadReport.Reason.INVALID_ROWS, tail.reason());
        final var limit = excel.read(new ByteArrayInputStream(data), Order.class,
                new ReadOptions(3, 3, 1), (v, n) -> null, batch -> fail());
        assertEquals(ReadReport.Reason.ERROR_LIMIT, limit.reason());
        final var failure = assertThrows(ExcelReadException.class, () -> excel.read(
                new ByteArrayInputStream(data), Order.class, (v, n) -> {
                    throw new IllegalStateException();
                }, batch -> fail()));
        assertEquals(Stage.VALIDATE, failure.stage());
        assertEquals(Delivery.NOT_DELIVERED, failure.batch().delivery());
    }
}
