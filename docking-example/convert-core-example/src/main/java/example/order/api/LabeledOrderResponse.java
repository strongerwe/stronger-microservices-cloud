package example.order.api;

import java.math.BigDecimal;

/**
 * 显示状态标签的订单响应，未命中时保留原码并返回空标签
 *
 * <p>类型：record；源文件：LabeledOrderResponse.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record LabeledOrderResponse(Long orderId, String status, BigDecimal amount, String statusLabel) {
}
