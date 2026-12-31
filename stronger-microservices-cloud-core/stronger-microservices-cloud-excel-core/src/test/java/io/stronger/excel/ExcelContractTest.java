package io.stronger.excel;

import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static io.stronger.excel.WorkbookSamples.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证列契约、选项校验及使用方可保留的批次和进度快照
 *
 * <p>类型：class；源文件：ExcelContractTest.java</p>
 * <p>创建时间：2026/12/31 15:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ExcelContractTest {

    @Test
    void validatesBeforeReadingAndKeepsSchemaOrder() throws IOException {
        assertEquals(new ReadOptions(1_000, 100_000, 100), ReadOptions.defaults());
        assertEquals(List.of("订单号", "数量", "可用"), ORDERS.columns().stream()
                .map(ExcelSchema.Column::name).toList());
        final var builder = ExcelSchema.bean("订单", Order::new);
        assertThrows(IllegalArgumentException.class, builder::build);
        builder.text("订单号", r -> r.id, (r, v) -> r.id = v);
        assertThrows(IllegalArgumentException.class,
                () -> builder.bool("订单号", r -> r.active, (r, v) -> r.active = v));
        assertThrows(IllegalArgumentException.class, () -> ExcelSchema.bean("非法/名称", Order::new));
        final var input = rows();
        final int before = input.available();
        for (final var o : List.of(new int[]{0, 1, 1}, new int[]{1, 0, 1}, new int[]{1, 1, -1}, new int[]{2, 1, 1})) {
            assertThrows(IllegalArgumentException.class,
                    () -> read(input, new ReadOptions(o[0], o[1], o[2]), new ArrayList<>()));
        }
        assertEquals(before, input.available());
    }

    @Test
    void deliversOnlyCompleteValidBatchesAndOneTail() throws IOException {
        for (final int count : List.of(4, 5)) {
            final var data = new Object[count + 1][];
            data[0] = row("first");
            data[1] = row();
            for (int i = 2; i <= count; i++) {
                data[i] = row("n" + i);
            }
            final var batches = new ArrayList<ExcelBatch<Order>>();
            final var report = read(rows(data), new ReadOptions(2, 9, 2), batches);
            assertEquals(count == 5 ? List.of(2, 2, 1) : List.of(2, 2),
                    batches.stream().map(b -> b.rows().size()).toList());
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(count, report.acknowledgedRows());
            assertEquals(count + 2, report.lastAcknowledgedRow());
            final var first = batches.getFirst();
            assertEquals(1, first.number());
            assertEquals(2, first.firstRow());
            assertEquals(4, first.lastRow());
            assertEquals("first", first.rows().getFirst().value().id);
            assertEquals("n2", first.rows().getLast().value().id);
            assertThrows(UnsupportedOperationException.class, () -> first.rows().clear());
        }
    }

    @Test
    void readsHeaderAndPreservesSparseValues() throws IOException {
        final var batches = new ArrayList<ExcelBatch<Order>>();
        final var empty = read(rows(), ReadOptions.defaults(), batches);
        assertEquals(ReadReport.Status.COMPLETED, empty.status());
        assertEquals(0, empty.checkedRows());
        assertNull(empty.lastAcknowledgedRow());
        assertTrue(batches.isEmpty());
        final var report = read(rows(row("001", 0, false), row(), row(" ", "  "), row(" 002 ", null, true),
                row(null, Integer.MIN_VALUE), row(null, Integer.MAX_VALUE)), ReadOptions.defaults(), batches);
        assertEquals(4, report.validRows());
        final var data = batches.getFirst().rows();
        assertEquals("001", data.getFirst().value().id);
        assertEquals(0, data.getFirst().value().quantity);
        assertEquals(false, data.getFirst().value().active);
        assertEquals(5, data.get(1).rowNumber());
        assertEquals(" 002 ", data.get(1).value().id);
        assertNull(data.get(1).value().quantity);
        assertTrue(data.get(1).value().active);
        assertEquals(Integer.MIN_VALUE, data.get(2).value().quantity);
        assertEquals(Integer.MAX_VALUE, data.get(3).value().quantity);
    }
}
