package example.json;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;
import io.stronger.mybatis.pagination.MybatisPlusPages;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import org.mapstruct.factory.Mappers;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 演示按列读写 JSON 列表后分页查询、整页解析字典并生成独立响应
 *
 * <p>类型：class；源文件：MybatisJsonExample.java</p>
 * <p>创建时间：2027/01/02 00:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public final class MybatisJsonExample {

    private static final OrderConvert CONVERT = Mappers.getMapper(OrderConvert.class);

    private MybatisJsonExample() {
    }

    /**
     * @param args 无需参数，示例只读写独立的 H2 内存库
     * @throws SQLException 初始化或关闭数据库失败
     */
    public static void main(final String[] args) throws SQLException {
        final var source = OrderDatabase.source();
        try (final var connection = source.getConnection()) {
            OrderDatabase.initialize(connection);
            final var sessions = OrderDatabase.sessions(source);
            try (final var session = sessions.openSession()) {
                final var mapper = session.getMapper(OrderMapper.class);
                final var order = mapper.find(100L, 1L);
                order.reviewerIds = List.of(7L);
                mapper.replaceLists(order);
                session.commit();
            }
            for (final boolean xml : new boolean[]{false, true}) {
                try (final var session = sessions.openSession()) {
                    final var result = page(session.getMapper(OrderMapper.class), 1L, xml);
                    System.out.println((xml ? "XML" : "BaseMapper") + " total=" + result.total()
                            + " first=" + result.items().getFirst());
                }
            }
        }
    }

    /**
     * @param mapper 当前会话的订单映射器
     * @param scopeId 服务端确定的可见范围，订单与字典共用此条件
     * @param xml 为 true 时使用 XML 查询，否则使用 BaseMapper
     * @return 按订单号降序排列的首页响应
     */
    static PageResult<OrderResponse> page(final OrderMapper mapper, final long scopeId, final boolean xml) {
        final var request = new PageRequest<>(1L, 100, null, null, scopeId);
        final PageResult<OrderRow> orders = MybatisPlusPages.selectPage(request, PagePolicy.byUniqueKey("id"),
                Map.of("id", "id"), (page, scope) -> xml ? mapper.pageByScope(page, scope)
                        : mapper.selectPage(page, new QueryWrapper<OrderRow>().eq("scope_id", scope)));

        // 在映射响应之前只查一次当前页涉及的状态。字段处理器和逐行转换均不查询数据库。
        final var resolver = new DictResolver(keys -> {
            final var codes = keys.stream().map(DictKey::code).toList();
            return mapper.statuses(scopeId, codes).stream()
                    .collect(Collectors.toMap(status -> statusKey(status.code()), OrderMapper.Status::title));
        });
        final var labels = resolver.resolve(orders.items().stream().map(row -> statusKey(row.status)).toList());
        return orders.map(row -> CONVERT.toResponse(row, labels.get(statusKey(row.status))));
    }

    private static DictKey statusKey(final String code) {
        return new DictKey("status", code);
    }
}
