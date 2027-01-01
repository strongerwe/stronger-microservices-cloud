package example.pagination;

import io.stronger.pagination.PageResult;
import io.stronger.pagination.PageSpec;
import io.stronger.pagination.sort.Direction;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 内存订单仓储，演示精确计数与无总数读取如何复用同一套筛选和排序规则
 *
 * <p>类型：class；源文件：OrderRepository.java</p>
 * <p>创建时间：2027/01/01 00:39</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
final class OrderRepository {

    private final List<Order> orders;
    private int countQueries;

    OrderRepository(final List<Order> orders) {
        this.orders = List.copyOf(orders);
    }

    /**
     * @param query 原始业务条件
     * @param spec 服务端已校验的分页规格
     * @return 同一数据集上的精确总数与当前页
     */
    PageResult<Order> findPage(final OrderQuery query, final PageSpec spec) {
        countQueries++;
        final long total = filtered(query).count();
        return PageResult.of(spec, total, readBatch(query, spec));
    }

    /**
     * @param query 原始业务条件
     * @param spec 按顺序应用全部排序项后再截取当前批
     * @return 当前批数据，不执行总数查询
     */
    List<Order> readBatch(final OrderQuery query, final PageSpec spec) {
        Comparator<Order> ordering = (left, right) -> 0;
        for (final var order : spec.orders()) {
            final var comparator = switch (order.key()) {
                case "id" -> Comparator.comparingInt(Order::id);
                case "createdAt" -> Comparator.comparingLong(Order::createdAt);
                default -> throw new IllegalArgumentException("排序字段未映射");
            };
            ordering = ordering.thenComparing(order.direction() == Direction.ASC ? comparator : comparator.reversed());
        }
        return filtered(query).sorted(ordering).skip(spec.offset()).limit(spec.pageSize()).toList();
    }

    private Stream<Order> filtered(final OrderQuery query) {
        return orders.stream().filter(order -> query == null || query.status() == null
                || query.status().equals(order.status()));
    }

    int countQueries() {
        return countQueries;
    }
}
