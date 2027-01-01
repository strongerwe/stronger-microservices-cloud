package example.mybatis;

import io.stronger.pagination.PageRequest;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 运行内存数据库中的两种分页查询和可选的免计数导出
 *
 * <p>类型：class；源文件：MybatisExample.java</p>
 * <p>创建时间：2027/01/01 09:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class MybatisExample {

    private MybatisExample() {
    }

    /**
     * @param args 可选的 Excel 输出路径，省略时只查询
     * @throws IOException 发布导出文件失败
     */
    public static void main(final String[] args) throws IOException {
        final var sessions = OrderDatabase.sessions(OrderDatabase.dataSource(), OrderDatabase.plugins(1));
        try (final var session = sessions.openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            final var request = new PageRequest<>(2L, 2, null, null, new OrderQuery("01", null));
            System.out.println("BaseMapper " + orders.standard(request).map(Order::id));
            System.out.println("XML " + orders.xml(request).map(Order::id));
            System.out.println("订单明细 " + orders.withItems(request));
        }
        if (args.length > 0) {
            final var target = Path.of(args[0]);
            OrderExport.write(sessions, new OrderQuery("01", 104L), target);
            System.out.println("已导出 " + target);
        }
    }
}
