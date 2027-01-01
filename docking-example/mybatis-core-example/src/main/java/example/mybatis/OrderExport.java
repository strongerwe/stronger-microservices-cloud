package example.mybatis;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.ExcelSchema;
import io.stronger.pagination.PageRequest;
import org.apache.ibatis.session.SqlSessionFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 逐批读取可见订单，在数据库会话和文件关闭成功后发布工作簿
 *
 * <p>类型：class；源文件：OrderExport.java</p>
 * <p>创建时间：2027/01/01 09:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
final class OrderExport {

    private static final int SIZE = 2;
    static final ExcelSchema<Row> SCHEMA = ExcelSchema.bean("订单", Row::new)
            .text("订单编号", row -> row.id, (row, value) -> row.id = value)
            .text("状态码", row -> row.status, (row, value) -> row.status = value)
            .build();

    private OrderExport() {
    }

    /**
     * @param sessions 由宿主配置分页插件的会话工厂
     * @param query 所有批次共用的条件
     * @param target 新文件的路径，已有文件不覆盖
     * @throws IOException 文件创建、写入或移动失败
     */
    static void write(final SqlSessionFactory sessions, final OrderQuery query, final Path target) throws IOException {
        final var staged = Files.createTempFile(target.toAbsolutePath().getParent(), "orders-", ".part");
        try {
            try (final var session = sessions.openSession();
                 final var output = Files.newOutputStream(staged)) {
                final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
                final var rows = Stream.generate(new Supplier<List<Order>>() {
                    private long page = 1;
                    private boolean finished;

                    @Override
                    public List<Order> get() {
                        if (finished) {
                            return List.of();
                        }
                        final var batch = orders.batch(new PageRequest<>(page++, SIZE, null, null, query));
                        finished = batch.size() < SIZE;
                        return batch;
                    }
                }).takeWhile(batch -> !batch.isEmpty()).flatMap(List::stream).map(Row::from);
                ExcelIO.write(output, SCHEMA, rows.iterator());
            }
            Files.move(staged, target);
        } catch (final IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(staged);
            } catch (final IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /**
     * 按文本写出订单编号与原始状态码的工作表行
     *
     * <p>类型：class；源文件：OrderExport.java</p>
     * <p>创建时间：2027/01/01 09:35</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    static final class Row {
        String id;
        String status;

        private static Row from(final Order order) {
            final var row = new Row();
            row.id = order.id().toString();
            row.status = order.status();
            return row;
        }
    }
}
