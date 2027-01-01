package io.stronger.pagination;

import io.stronger.pagination.exception.InvalidPageRequestException;
import io.stronger.pagination.sort.Direction;
import io.stronger.pagination.sort.SortOrder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 按查询场景登记允许的排序字段，解析请求时为同值记录补上唯一键
 *
 * <p>类型：class；源文件：PagePolicy.java</p>
 * <p>创建时间：2027/01/01 00:36</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class PagePolicy {

    private final String uniqueKey;
    private final Set<String> allowed;
    private final SortOrder defaultOrder;

    private PagePolicy(final String uniqueKey, final Set<String> allowed, final SortOrder defaultOrder) {
        this.uniqueKey = uniqueKey;
        this.allowed = Set.copyOf(allowed);
        this.defaultOrder = defaultOrder;
    }

    /**
     * 创建只允许按唯一键排序的策略，默认降序。
     *
     * @param key 应用保证在查询结果中非空且唯一的逻辑键
     * @return 可复用的初始策略
     */
    public static PagePolicy byUniqueKey(final String key) {
        checkKey(key);
        return new PagePolicy(key, Set.of(key), new SortOrder(key, Direction.DESC));
    }

    /**
     * @param keys 允许调用方选择的逻辑字段，实际列或比较器由仓储映射
     * @return 增加字段后的新策略，原策略保持不变
     */
    public PagePolicy allowSort(final String... keys) {
        final var expanded = new HashSet<>(allowed);
        for (final String key : keys) {
            checkKey(key);
            expanded.add(key);
        }
        return new PagePolicy(uniqueKey, expanded, defaultOrder);
    }

    /**
     * @param key 已登记的默认排序字段
     * @param direction 省略排序参数时使用的方向
     * @return 采用新默认顺序的策略
     */
    public PagePolicy defaultSort(final String key, final Direction direction) {
        checkKey(key);
        if (!allowed.contains(key) || direction == null) {
            throw new IllegalArgumentException("默认排序需要已登记的字段和方向");
        }
        return new PagePolicy(uniqueKey, allowed, new SortOrder(key, direction));
    }

    /**
     * 解析分页与排序字段，保持请求及业务条件不变。
     *
     * @param request 泛型分页请求，页码和页长缺省时分别取 1 和 10
     * @return 已校验的分页范围与按优先级排列的排序项
     * @throws InvalidPageRequestException 分页越界、偏移溢出或排序参数不合法
     */
    public PageSpec resolve(final PageRequest<?> request) {
        final long pageNo = request.pageNo() == null ? 1L : request.pageNo();
        final int pageSize = request.pageSize() == null ? 10 : request.pageSize();
        final var order = resolveOrder(request.sortBy(), request.direction());
        final var orders = uniqueKey.equals(order.key())
                ? List.of(order)
                : List.of(order, new SortOrder(uniqueKey, order.direction()));
        return new PageSpec(pageNo, pageSize, orders);
    }

    private SortOrder resolveOrder(final String key, final String direction) {
        if (key == null && direction == null) {
            return defaultOrder;
        }
        if (key == null || !allowed.contains(key)) {
            throw new InvalidPageRequestException("sortBy", "必须指定一个已登记的排序字段");
        }
        return switch (direction) {
            case "ASC" -> new SortOrder(key, Direction.ASC);
            case "DESC" -> new SortOrder(key, Direction.DESC);
            case null, default -> throw new InvalidPageRequestException("direction", "必须为 ASC 或 DESC");
        };
    }

    private static void checkKey(final String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("排序字段不能为空");
        }
    }
}
