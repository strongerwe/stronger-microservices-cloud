package example.pagination;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.sort.Direction;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 演示订单列表整页取标签与 Excel 导出分批取数
 *
 * <p>类型：class；源文件：PaginationExample.java</p>
 * <p>创建时间：2027/01/01 00:39</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class PaginationExample {

    static final PagePolicy ORDERS = PagePolicy.byUniqueKey("id")
            .allowSort("createdAt")
            .defaultSort("createdAt", Direction.DESC);

    private static final Map<DictKey, String> LABELS = Map.of(
            new DictKey("status", "01"), "已支付",
            new DictKey("status", "02"), "已取消",
            new DictKey("channel", "01"), "小程序",
            new DictKey("channel", "02"), "门店");

    private PaginationExample() {
    }

    /**
     * @param args 可选的新文件路径，指定时额外导出全部符合条件的订单
     * @throws IOException 文件创建或发布失败
     */
    public static void main(final String[] args) throws IOException {
        final var repository = new OrderRepository(List.of(
                new Order(103, 1, "01", "02"), new Order(106, 2, "02", "01"),
                new Order(102, 1, "01", "01"), new Order(105, 1, "01", "02"),
                new Order(101, 1, "01", "01"), new Order(104, 1, "01", "02")));
        final var resolver = new DictResolver(keys -> keys.stream().filter(LABELS::containsKey)
                .collect(Collectors.toMap(key -> key, LABELS::get)));
        final var query = new OrderQuery("01");
        final var request = new PageRequest<>(2L, 2, null, null, query);
        final var page = query(request, repository, resolver);
        System.out.println(page);
        if (args.length > 0) {
            final var rows = OrderExport.rows(query, repository::readBatch);
            OrderExport.write(Path.of(args[0]), rows);
            System.out.println("已导出全部匹配订单，列表与导出合计计数次数=" + repository.countQueries());
        }
    }

    /**
     * @param request 包含可空业务条件的请求
     * @param repository 提供计数和当前页数据的仓储
     * @param resolver 仅在映射之前批量查询标签
     * @return 保留原码、标签和原始分页信息的订单页
     */
    static PageResult<OrderView> query(final PageRequest<OrderQuery> request,
                                       final OrderRepository repository, final DictResolver resolver) {
        final var spec = ORDERS.resolve(request);
        final var page = repository.findPage(request.params(), spec);
        final var keys = new ArrayList<DictKey>();
        for (final var row : page.items()) {
            keys.add(new DictKey("status", row.status()));
            keys.add(new DictKey("channel", row.channel()));
        }
        final var labels = resolver.resolve(keys);
        return page.map(row -> new OrderView(row.id(), row.status(), labels.get(new DictKey("status", row.status())),
                row.channel(), labels.get(new DictKey("channel", row.channel()))));
    }

    /**
     * 保留订单编号、状态与渠道原码及各自的标签
     *
     * <p>类型：record；源文件：PaginationExample.java</p>
     * <p>创建时间：2027/01/01 00:39</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record OrderView(int id, String status, String statusLabel, String channel, String channelLabel) {
    }
}
