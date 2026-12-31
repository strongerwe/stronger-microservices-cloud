package example.excel;

import io.stronger.dict.DictLoadException;
import io.stronger.excel.ExcelIO;
import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 演示单表往返、坏批拒绝、保存结果未知与发布前撤销临时输出
 *
 * <p>类型：class；源文件：ExcelExample.java</p>
 * <p>创建时间：2026/12/31 16:07</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelExample {

    private static final ReadOptions OPTIONS = new ReadOptions(2, 100, 10);

    private ExcelExample() {
    }

    static void main(final String[] args) throws IOException {
        final Path directory = Files.createTempDirectory("orders-");
        final Path file = directory.resolve("orders.xlsx");
        try {
            final var pages = new OrderPages(0);
            publish(file, pages);
            pages.verifyClosed();
            importOrders(file);
            rejectThirdBatch(file);
            failThirdBatch(file);
            failSecondPage(directory.resolve("incomplete.xlsx"));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    private static void publish(final Path destination, final OrderPages pages) throws IOException {
        final var staging = Files.createTempFile(destination.getParent(), "pending-", ".xlsx");
        try {
            try (final var cursor = pages.open(); final var output = Files.newOutputStream(staging)) {
                ExcelIO.write(output, OrderRow.SCHEMA, cursor.iterator());
            }
            Files.move(staging, destination);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static void importOrders(final Path file) throws IOException {
        final var channels = new ArrayList<String>();
        try (final var input = Files.newInputStream(file)) {
            final var report = ExcelIO.read(input, OrderRow.SCHEMA, OPTIONS, (row, number) -> null,
                    batch -> saveByCode(batch, channels));
            require(report.status() == ReadReport.Status.COMPLETED && report.acknowledgedBatches() == 4
                    && report.acknowledgedRows() == 8);
            require(channels.equals(List.of("01", "02", "99", "01", "01", "02", "99", "01")));
            System.out.printf("正常导入 确认=%d 渠道原码=%s%n", report.acknowledgedRows(), channels);
        }
    }

    private static void saveByCode(final ExcelBatch<OrderRow> batch, final List<String> channels) {
        for (final var item : batch.rows()) {
            final var row = item.value();
            // 核对示例文件的展示效果。实际写入只使用编码。
            require("99".equals(row.channel) ? row.channelLabel == null : "门店".equals(row.channelLabel));
            require("0".equals(row.status) ? "待支付".equals(row.statusLabel) : "已支付".equals(row.statusLabel));
            channels.add(row.channel);
        }
    }

    private static void rejectThirdBatch(final Path file) throws IOException {
        final var calls = new AtomicInteger();
        try (final var input = Files.newInputStream(file)) {
            final var report = ExcelIO.read(input, OrderRow.SCHEMA, OPTIONS,
                    (row, number) -> row.quantity > 5 ? new ValidationError("数量", "LIMIT", "单笔最多 5 件") : null,
                    batch -> calls.incrementAndGet());
            final var error = report.errors().getFirst();
            require(report.status() == ReadReport.Status.INVALID && calls.get() == 2
                    && error.rowNumber() == 7 && error.columnNumber() == 2 && report.acknowledgedRows() == 4);
            System.out.printf("校验拒绝 第%d行第%d列 确认=%d 第三批未调用保存%n",
                    error.rowNumber(), error.columnNumber(), report.acknowledgedRows());
        }
    }

    private static void failThirdBatch(final Path file) throws IOException {
        try (final var input = Files.newInputStream(file)) {
            ExcelIO.read(input, OrderRow.SCHEMA, OPTIONS, (row, number) -> null, batch -> {
                if (batch.number() == 3) {
                    throw new IllegalStateException("保存响应超时");
                }
            });
            throw new IllegalStateException("第三批应当抛错");
        } catch (final ExcelReadException failure) {
            final var batch = failure.batch();
            require(failure.stage() == ExcelReadException.Stage.CONSUME
                    && batch.delivery() == ExcelReadException.Delivery.UNKNOWN
                    && failure.report().acknowledgedRows() == 4);
            System.out.printf("保存异常 确认=%d 第%d至%d行=%s 请先对账%n", failure.report().acknowledgedRows(),
                    batch.firstRow(), batch.lastRow(), batch.delivery());
        }
    }

    private static void failSecondPage(final Path file) throws IOException {
        final var pages = new OrderPages(2);
        try {
            publish(file, pages);
            throw new IllegalStateException("不应发布残缺文件");
        } catch (final ExcelWriteException failure) {
            require(failure.stage() == ExcelWriteException.Stage.FETCH && failure.processedRows() == 4
                    && failure.getCause() instanceof DictLoadException
                    && failure.getCause().getCause() instanceof IllegalStateException && Files.notExists(file));
            pages.verifyClosed();
            System.out.println("第二页字典加载失败 已丢弃临时输出，未发布文件");
        }
    }

    private static void require(final boolean condition) {
        if (!condition) {
            throw new IllegalStateException("示例结果与预期不符");
        }
    }
}
