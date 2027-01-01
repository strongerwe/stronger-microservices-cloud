package io.stronger.mybatis.pagination;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.PageSpec;
import io.stronger.pagination.sort.Direction;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * 将分页策略和业务条件适配到 MyBatis-Plus 的计数查询与分批查询
 *
 * <p>类型：class；源文件：MybatisPlusPages.java</p>
 * <p>创建时间：2027/01/01 09:29</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class MybatisPlusPages {

    private MybatisPlusPages() {
    }

    /**
     * 查询带精确总数的一页。权限与筛选条件由业务查询提供，排序和分页交给宿主分页插件。
     *
     * @param request 分页请求，业务条件按原引用传入查询
     * @param policy 本次查询的排序规则
     * @param columns 服务端预设的逻辑键到列名的映射
     * @param query 接收新分页对象和业务条件的 Mapper 调用
     * @param <Q> 业务条件类型
     * @param <T> 结果行类型
     * @return 保留请求页码、页长和精确总数的查询结果
     * @throws IllegalArgumentException 请求、列映射或分页结果无效
     * @throws IllegalStateException 插件或回调改写了分页参数
     */
    public static <Q, T> PageResult<T> selectPage(final PageRequest<Q> request, final PagePolicy policy,
                                                  final Map<String, String> columns,
                                                  final BiFunction<Page<T>, Q, IPage<T>> query) {
        final var spec = policy.resolve(request);
        final var result = execute(spec, columns, true, request.params(), query);
        return PageResult.of(spec, result.getTotal(), result.getRecords());
    }

    /**
     * 只读取当前批次，不查询总数。调用方在返回行数小于页长时停止，否则推进页码。
     *
     * @param request 本批页码、页长及原始业务条件
     * @param policy 与列表查询共用的排序规则
     * @param columns 服务端预设的逻辑键到列名的映射
     * @param query 接收免计数分页对象和业务条件的 Mapper 调用
     * @param <Q> 业务条件类型
     * @param <T> 结果行类型
     * @return 不超过页长的只读列表，保留原行对象和顺序
     * @throws IllegalArgumentException 请求、列映射或批次数据无效
     * @throws IllegalStateException 插件或回调改写了分页参数
     */
    public static <Q, T> List<T> selectBatch(final PageRequest<Q> request, final PagePolicy policy,
                                             final Map<String, String> columns,
                                             final BiFunction<Page<T>, Q, IPage<T>> query) {
        final var spec = policy.resolve(request);
        final var rows = execute(spec, columns, false, request.params(), query).getRecords();
        if (rows == null || rows.size() > spec.pageSize()) {
            throw new IllegalArgumentException("批次列表不能为空引用且不能超过请求页长");
        }
        try {
            return List.copyOf(rows);
        } catch (final NullPointerException ex) {
            throw new IllegalArgumentException("批次不能包含空行", ex);
        }
    }

    private static <Q, T> IPage<T> execute(final PageSpec spec, final Map<String, String> columns,
                                            final boolean count, final Q params,
                                            final BiFunction<Page<T>, Q, IPage<T>> query) {
        final var page = new Page<T>(spec.pageNo(), spec.pageSize(), count);
        for (final var order : spec.orders()) {
            final String column = columns.get(order.key());
            if (column == null || column.isBlank()) {
                throw new IllegalArgumentException("缺少排序列映射：" + order.key());
            }
            page.addOrder(order.direction() == Direction.ASC ? OrderItem.asc(column) : OrderItem.desc(column));
        }

        final var result = query.apply(page, params);
        if (result == null) {
            throw new IllegalArgumentException("分页查询未返回结果页");
        }
        // 插件可能原地修改 Page，自定义 Mapper 也可以返回独立的结果页。
        checkPage(spec, count, page);
        if (result != page) {
            checkPage(spec, count, result);
        }
        return result;
    }

    private static void checkPage(final PageSpec spec, final boolean count, final IPage<?> page) {
        if (page.getCurrent() != spec.pageNo() || page.getSize() != spec.pageSize() || page.searchCount() != count) {
            throw new IllegalStateException("查询改变了页码、页长或计数模式，请检查分页插件与 Mapper 配置");
        }
    }
}
