package example.pagination;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.ExcelSchema;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 逐批读取订单并在写出与关闭全部成功后发布 Excel 文件
 *
 * <p>类型：class；源文件：OrderExport.java</p>
 * <p>创建时间：2027/01/01 00:40</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
final class OrderExport {

    private static final int BATCH_SIZE = 2;
    static final ExcelSchema<Row> SCHEMA = ExcelSchema.bean("订单", Row::new)
            .integer("订单编号", row -> row.id, (row, value) -> row.id = value)
            .text("状态码", row -> row.status, (row, value) -> row.status = value)
            .text("渠道码", row -> row.channel, (row, value) -> row.channel = value)
            .build();

    private OrderExport() {
    }

    /**
     * @param query 所有批次共用的筛选条件
     * @param fetch 只返回当前批的读取方法，不查询总数
     * @return 由写出方法接管的顺序流，读到不足一批即停止
     */
    static Stream<Row> rows(final OrderQuery query, final BiFunction<OrderQuery, PageSpec, List<Order>> fetch) {
        return Stream.generate(new Supplier<List<Order>>() {
            private long pageNo = 1;
            private boolean finished;

            @Override
            public List<Order> get() {
                if (finished) {
                    return List.of();
                }
                final var request = new PageRequest<>(pageNo++, BATCH_SIZE, null, null, query);
                final var batch = fetch.apply(request.params(), PaginationExample.ORDERS.resolve(request));
                finished = batch.size() < BATCH_SIZE;
                return batch;
            }
        }).takeWhile(batch -> !batch.isEmpty()).flatMap(List::stream).map(Row::from);
    }

    /**
     * @param target 待发布的新文件，不覆盖已有文件
     * @param rows 由本方法负责关闭的数据流
     * @throws IOException 临时文件创建、关闭或移动失败
     */
    static void write(final Path target, final Stream<Row> rows) throws IOException {
        Path staged = null;
        try {
            try (rows) {
                staged = Files.createTempFile(target.toAbsolutePath().getParent(), "orders-", ".part");
                try (final var output = Files.newOutputStream(staged)) {
                    ExcelIO.write(output, SCHEMA, rows.iterator());
                }
            }
            Files.move(staged, target);
        } catch (final IOException | RuntimeException | Error failure) {
            if (staged != null) {
                try {
                    Files.deleteIfExists(staged);
                } catch (final IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    /**
     * Excel 往返使用的订单行，保留状态和渠道原码
     *
     * <p>类型：class；源文件：OrderExport.java</p>
     * <p>创建时间：2027/01/01 00:40</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    static final class Row {
        Integer id;
        String status;
        String channel;

        private static Row from(final Order order) {
            final var row = new Row();
            row.id = order.id();
            row.status = order.status();
            row.channel = order.channel();
            return row;
        }
    }
}
