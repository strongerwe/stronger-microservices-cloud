package example.order.api;

/**
 * 新增订单时允许客户端提交的字段
 *
 * <p>类型：record；源文件：CreateOrderRequest.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record CreateOrderRequest(String note) {
}
