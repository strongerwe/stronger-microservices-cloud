package io.stronger.excel.dict;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelReadException.Delivery;
import io.stronger.excel.exception.ExcelReadException.Stage;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static io.stronger.excel.dict.DictSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证原始错误、字典拒绝和保存故障的优先级及确认边界
 *
 * <p>类型：class；源文件：BatchProgressTest.java</p>
 * <p>创建时间：2026/12/31 17:49</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class BatchProgressTest {

    @Test
    void checksAllPhysicalTypesBeforeDictionaryMappingsAndBusinessRules() throws IOException {
        final var schema = base().choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v)
                .pair("原码", "展示", CHANNEL, r -> r.other, (r, v) -> r.other = v).build();
        final var headers = cells("单号", "渠道", "原码", "展示");
        final var expired = rows(headers, cells("1", "secret", "99", "不采纳"));
        final var formula = edit(expired, book -> {
            final var cell = book.getSheetAt(0).getRow(1).getCell(2);
            cell.setCellFormula("1+1");
            cell.setCellValue(2.0);
        });
        final var wrongCode = rows(headers, cells("1", "门店 [02]", "99"));
        final var valid = rows(headers, cells("1", "门店 [02]", "01"));
        final var calls = new AtomicInteger();
        final var data = List.of(formula, expired, wrongCode, valid);
        for (int i = 0; i < data.size(); i++) {
            final var report = IO.read(new ByteArrayInputStream(data.get(i)), schema, ReadOptions.defaults(),
                    (r, n) -> {
                        calls.incrementAndGet();
                        return new ValidationError("单号", "BUSINESS", "业务提示".repeat(100));
                    }, batch -> fail());
            assertEquals(1, report.invalidRows());
            final var issue = report.errors().getFirst();
            assertEquals(List.of(3, 2, 3, 1).get(i), issue.columnNumber());
            assertEquals(List.of("FORMULA", "DICT_CHOICE_INVALID", "DICT_CODE_UNKNOWN", "BUSINESS").get(i),
                    issue.error().code());
            assertTrue(issue.error().message().length() <= 256);
            assertFalse(issue.error().message().contains("secret"));
            assertFalse(issue.error().message().contains("门店"));
            assertEquals(i == 3 ? 1 : 0, calls.get());
        }
    }

    @Test
    void distinguishesInvalidThirdBatchFromUnknownCommit() throws IOException {
        final var lines = IntStream.rangeClosed(2, 3_003).mapToObj(i -> cells("单" + i, "门店 [02]"))
                .toArray(String[][]::new);
        final var headers = cells("单号", "渠道");
        lines[2_105 - 2][1] = "失效";
        final var calls = new ArrayList<Integer>();
        final var bad = IO.read(new ByteArrayInputStream(rows(headers, lines)), CHOICE, ReadOptions.defaults(),
                (r, n) -> null, batch -> calls.add(batch.number()));
        assertEquals(ReadReport.Status.INVALID, bad.status());
        assertEquals(List.of(1, 2), calls);
        assertEquals(2_105, bad.errors().getFirst().rowNumber());
        assertEquals(2, bad.errors().getFirst().columnNumber());
        assertEquals(2_999, bad.validRows());
        calls.clear();
        lines[2_105 - 2][1] = "门店 [02]";
        final var good = rows(headers, lines);
        final var cause = new IllegalStateException("private save failure");
        final var error = assertThrows(ExcelReadException.class, () -> IO.read(new ByteArrayInputStream(good),
                CHOICE, ReadOptions.defaults(), (r, n) -> null, batch -> {
                    calls.add(batch.number());
                    if (batch.number() == 3) {
                        throw cause;
                    }
                }));
        assertEquals(List.of(1, 2, 3), calls);
        assertEquals(Stage.CONSUME, error.stage());
        assertEquals(new ExcelReadException.BatchInfo(3, 2_002, 3_001, Delivery.UNKNOWN), error.batch());
        assertSame(cause, error.getCause());
        assertFalse(error.getMessage().contains("private"));
        assertEquals(3_000, error.report().validRows());
        for (final var report : List.of(bad, error.report())) {
            assertEquals(3_000, report.checkedRows());
            assertEquals(2_000, report.acknowledgedRows());
            assertEquals(2_001, report.lastAcknowledgedRow());
            assertEquals(2, report.acknowledgedBatches());
        }
    }

    @Test
    void rejectsBadTailHonorsLimitsAndDoesNotDeliverWhenValidatorThrows() throws IOException {
        final var ok = cells("a", "线上 [03]");
        final var bad = cells("b", "过期");
        final var data = rows(cells("单号", "渠道"), ok, ok, bad);
        final var report = IO.read(new ByteArrayInputStream(data), CHOICE, new ReadOptions(2, 4, 2),
                (r, n) -> null, batch -> assertEquals(1, batch.number()));
        assertEquals(ReadReport.Reason.INVALID_ROWS, report.reason());
        assertEquals(2, report.acknowledgedRows());
        final var limit = IO.read(new ByteArrayInputStream(data), CHOICE, new ReadOptions(3, 3, 1),
                (r, n) -> null, batch -> fail());
        assertEquals(ReadReport.Status.LIMIT_REACHED, limit.status());
        assertEquals(ReadReport.Reason.ERROR_LIMIT, limit.reason());
        assertEquals(4, limit.errors().getFirst().rowNumber());
        final var gap = rows(cells("单号", "渠道"), bad, cells(), ok);
        final var rowLimit = IO.read(new ByteArrayInputStream(gap), CHOICE, new ReadOptions(2, 2, 2),
                (r, n) -> null, batch -> fail());
        assertEquals(ReadReport.Reason.ROW_LIMIT, rowLimit.reason());
        assertEquals(1, rowLimit.invalidRows());
        final var error = assertThrows(ExcelReadException.class, () -> IO.read(new ByteArrayInputStream(data),
                CHOICE, ReadOptions.defaults(), (r, n) -> { throw new IllegalStateException(); }, batch -> fail()));
        assertEquals(Stage.VALIDATE, error.stage());
        assertEquals(Delivery.NOT_DELIVERED, error.batch().delivery());
        assertEquals(0, error.report().invalidRows());
    }
}
