package io.stronger.pagination;

import io.stronger.pagination.exception.InvalidPageRequestException;
import io.stronger.pagination.sort.SortOrder;

import java.util.List;

/**
 * 保存分页策略校验后的取数范围和排序顺序
 *
 * <p>类型：class；源文件：PageSpec.java</p>
 * <p>创建时间：2027/01/01 00:36</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class PageSpec {

    private final long pageNo;
    private final int pageSize;
    private final long offset;
    private final List<SortOrder> orders;

    PageSpec(final long pageNo, final int pageSize, final List<SortOrder> orders) {
        this.offset = checkedOffset(pageNo, pageSize);
        this.pageNo = pageNo;
        this.pageSize = pageSize;
        this.orders = List.copyOf(orders);
    }

    /**
     * @param pageNo 从 1 开始的页码
     * @param pageSize 每页 1 至 100 条
     * @return 从 0 开始的偏移，超出长整数范围时拒绝查询
     */
    static long checkedOffset(final long pageNo, final int pageSize) {
        if (pageNo < 1) {
            throw new InvalidPageRequestException("pageNo", "必须大于 0");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidPageRequestException("pageSize", "必须在 1 至 100 之间");
        }
        try {
            return Math.multiplyExact(pageNo - 1, (long) pageSize);
        } catch (final ArithmeticException ex) {
            throw new InvalidPageRequestException("pageNo", "对应的分页偏移超出长整数范围");
        }
    }

    /** @return 从 1 开始的页码 */
    public long pageNo() {
        return pageNo;
    }

    /** @return 本次查询允许返回的最大行数 */
    public int pageSize() {
        return pageSize;
    }

    /** @return 排序后应跳过的记录数 */
    public long offset() {
        return offset;
    }

    /** @return 仓储应当依次应用的只读排序项 */
    public List<SortOrder> orders() {
        return orders;
    }
}
