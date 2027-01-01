package example.mybatis;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.stronger.mybatis.pagination.MybatisPlusPages;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.sort.Direction;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 用相同的订单分页契约演示标准 Mapper、XML 和明细装配
 *
 * <p>类型：class；源文件：OrderRepository.java</p>
 * <p>创建时间：2027/01/01 09:34</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
final class OrderRepository {

    static final PagePolicy ORDERS = PagePolicy.byUniqueKey("id")
            .allowSort("createdAt", "amount")
            .defaultSort("createdAt", Direction.DESC);
    static final Map<String, String> COLUMNS = Map.of(
            "createdAt", "create_time", "id", "id", "amount", "amount");

    private final OrderMapper mapper;

    OrderRepository(final OrderMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * @param request 订单查询请求，可省略业务条件
     * @return 使用 BaseMapper 的订单页
     */
    PageResult<Order> standard(final PageRequest<OrderQuery> request) {
        return MybatisPlusPages.selectPage(request, ORDERS, COLUMNS, (page, query) -> {
            final var wrapper = new QueryWrapper<Order>();
            if (query != null) {
                wrapper.eq(query.status() != null, "status", query.status())
                        .le(query.maxId() != null, "id", query.maxId());
            }
            return mapper.selectPage(page, wrapper);
        });
    }

    /**
     * @param request 与标准查询相同的请求
     * @return 使用自定义 XML 的订单页
     */
    PageResult<Order> xml(final PageRequest<OrderQuery> request) {
        return MybatisPlusPages.selectPage(request, ORDERS, COLUMNS, mapper::selectOrderPage);
    }

    /**
     * @param request 订单查询请求
     * @return 按订单分页的明细视图，每个非空页只追加一次明细查询
     */
    PageResult<Details> withItems(final PageRequest<OrderQuery> request) {
        final var page = xml(request);
        final var ids = page.items().stream().map(Order::id).toList();
        final var items = ids.isEmpty() ? Map.<Long, List<OrderMapper.Item>>of()
                : mapper.selectItems(ids).stream().collect(Collectors.groupingBy(OrderMapper.Item::orderId));
        return page.map(order -> new Details(order.id(), items.getOrDefault(order.id(), List.of())));
    }

    /**
     * @param request 本批次的页码、页长和固定筛选范围
     * @return 当前批次的订单，不查询总数
     */
    List<Order> batch(final PageRequest<OrderQuery> request) {
        return MybatisPlusPages.selectBatch(request, ORDERS, COLUMNS, mapper::selectOrderPage);
    }

    /**
     * 一笔订单及其所有可见明细
     *
     * <p>类型：record；源文件：OrderRepository.java</p>
     * <p>创建时间：2027/01/01 09:34</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record Details(Long id, List<OrderMapper.Item> items) {
    }
}
