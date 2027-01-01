package io.stronger.pagination;

import io.stronger.pagination.exception.InvalidPageRequestException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 保存精确总数和当前页的只读行列表，支持保留分页信息的一对一转换
 *
 * <p>类型：record；源文件：PageResult.java</p>
 * <p>创建时间：2027/01/01 00:37</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record PageResult<T>(long pageNo, int pageSize, long total, List<T> items) {

    /**
     * 对直接构造和反序列化使用相同的完整性检查。
     *
     * @param pageNo 原请求的页码
     * @param pageSize 原请求的每页条数
     * @param total 同一查询条件下的精确总行数
     * @param items 当前页的全部行，越过末页时传空列表
     * @throws IllegalArgumentException 分页范围非法、行数不符或包含空行
     */
    public PageResult {
        final long offset = resultOffset(pageNo, pageSize);
        if (total < 0) {
            throw new IllegalArgumentException("总行数不能为负数");
        }
        final long expected = Math.min(pageSize, Math.max(0L, total - offset));
        if (items == null || items.size() != expected) {
            throw new IllegalArgumentException("当前页应包含 " + expected + " 行");
        }
        try {
            items = List.copyOf(items);
        } catch (final NullPointerException ex) {
            throw new IllegalArgumentException("分页结果不能包含空行", ex);
        }
    }

    private static long resultOffset(final long pageNo, final int pageSize) {
        try {
            return PageSpec.checkedOffset(pageNo, pageSize);
        } catch (final InvalidPageRequestException ex) {
            // 结果的元数据错误由数据提供方处理，不能映射为客户端请求错误。
            throw new IllegalArgumentException("分页结果无效，" + ex.getMessage(), ex);
        }
    }

    /**
     * 使用已校验的请求位置组装结果，越界时保留请求的页码。
     *
     * @param spec 查询实际使用的分页规格
     * @param total 精确总行数
     * @param rows 当前页的行，结构将被浅拷贝
     * @param <T> 行类型
     * @return 保留请求位置的分页结果
     */
    public static <T> PageResult<T> of(final PageSpec spec, final long total, final List<T> rows) {
        if (spec == null) {
            throw new IllegalArgumentException("分页规格不能为空");
        }
        return new PageResult<>(spec.pageNo(), spec.pageSize(), total, rows);
    }

    /** @return 总页数，空结果为 0 */
    public long totalPages() {
        return total == 0 ? 0 : 1 + (total - 1) / pageSize;
    }

    /** @return 按本次总数计算是否还有下一页 */
    public boolean hasNext() {
        return pageNo < totalPages();
    }

    /**
     * 按原顺序逐行转换，空页不调用转换函数，抛错时立即停止并保留原异常。
     *
     * @param mapper 一对一转换函数，不可返回空引用
     * @param <R> 转换后的行类型
     * @return 与原页具有相同页码、页长和总数的结果
     */
    public <R> PageResult<R> map(final Function<? super T, ? extends R> mapper) {
        if (mapper == null) {
            throw new IllegalArgumentException("转换函数不能为空");
        }
        final var rows = new ArrayList<R>(items.size());
        for (final T item : items) {
            final R row = mapper.apply(item);
            if (row == null) {
                throw new IllegalArgumentException("转换函数不能返回空行");
            }
            rows.add(row);
        }
        return new PageResult<>(pageNo, pageSize, total, rows);
    }
}
