package example.pagination;

/**
 * 通过订单状态筛选，空状态表示不限制
 *
 * <p>类型：record；源文件：OrderQuery.java</p>
 * <p>创建时间：2027/01/01 00:39</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
record OrderQuery(String status) {
}
