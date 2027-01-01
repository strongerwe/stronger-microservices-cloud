package example.pagination;

/**
 * 订单查询使用的内存数据，状态和渠道保留原码
 *
 * <p>类型：record；源文件：Order.java</p>
 * <p>创建时间：2027/01/01 00:39</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
record Order(int id, long createdAt, String status, String channel) {
}
