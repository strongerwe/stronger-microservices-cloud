package io.stronger.excel;

import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 用独立的 XSSF 对象模型制作导入样本并追踪调用方流
 *
 * <p>类型：class；源文件：WorkbookSamples.java</p>
 * <p>创建时间：2026/12/31 15:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class WorkbookSamples {

    static final ExcelSchema<Order> ORDERS = ExcelSchema.bean("订单", Order::new)
            .text("订单号", r -> r.id, (r, v) -> r.id = v)
            .integer("数量", r -> r.quantity, (r, v) -> r.quantity = v)
            .bool("可用", r -> r.active, (r, v) -> r.active = v)
            .build();

    private WorkbookSamples() {
    }

    /**
     * 包含三种受支持类型的测试订单
     *
     * <p>类型：class；源文件：WorkbookSamples.java</p>
     * <p>创建时间：2026/12/31 15:58</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    static final class Order {
        String id;
        Integer quantity;
        Boolean active;

        Order() {
        }

        Order(final String id, final Integer quantity, final Boolean active) {
            this.id = id;
            this.quantity = quantity;
            this.active = active;
        }
    }

    /**
     * 记录输入流是否被组件关闭
     *
     * <p>类型：class；源文件：WorkbookSamples.java</p>
     * <p>创建时间：2026/12/31 15:58</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    static final class Input extends ByteArrayInputStream {
        boolean closed;

        Input(final byte[] data) {
            super(data);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    /**
     * 记录输出流是否被组件关闭
     *
     * <p>类型：class；源文件：WorkbookSamples.java</p>
     * <p>创建时间：2026/12/31 15:58</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    static final class Output extends ByteArrayOutputStream {
        boolean closed;

        @Override
        public void close() {
            closed = true;
        }
    }

    static Input workbook(final Consumer<XSSFWorkbook> edit, final Object[]... data) throws IOException {
        try (final var book = new XSSFWorkbook(); final var out = new ByteArrayOutputStream()) {
            final var sheet = book.createSheet("订单");
            final var header = sheet.createRow(0);
            header.createCell(0).setCellValue("订单号");
            header.createCell(1).setCellValue("数量");
            header.createCell(2).setCellValue("可用");
            for (int i = 0; i < data.length; i++) {
                final var row = sheet.createRow(i + 1);
                for (int j = 0; j < data[i].length; j++) {
                    switch (data[i][j]) {
                        case null -> { }
                        case String s -> row.createCell(j).setCellValue(s);
                        case Boolean b -> row.createCell(j).setCellValue(b);
                        case Number n -> row.createCell(j).setCellValue(n.doubleValue());
                        default -> throw new IllegalArgumentException();
                    }
                }
            }
            edit.accept(book);
            book.write(out);
            return new Input(out.toByteArray());
        }
    }

    static Input rows(final Object[]... data) throws IOException {
        return workbook(book -> { }, data);
    }

    static Object[] row(final Object... cells) {
        return cells;
    }

    static ReadReport read(final Input input, final ReadOptions options, final List<ExcelBatch<Order>> batches) {
        try {
            return ExcelIO.read(input, ORDERS, options, (value, number) -> null, batches::add);
        } finally {
            assertFalse(input.closed);
        }
    }
}
