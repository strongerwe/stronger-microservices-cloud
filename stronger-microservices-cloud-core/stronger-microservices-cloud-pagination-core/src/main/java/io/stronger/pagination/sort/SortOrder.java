package io.stronger.pagination.sort;

/**
 * 服务端登记的逻辑排序键和本次查询方向
 *
 * <p>类型：record；源文件：SortOrder.java</p>
 * <p>创建时间：2027/01/01 00:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record SortOrder(String key, Direction direction) {
}
