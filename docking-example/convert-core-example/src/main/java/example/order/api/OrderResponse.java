package example.order.api;

import java.math.BigDecimal;

/**
 * 订单详情、列表和分页共用的公开字段
 *
 * <p>类型：record；源文件：OrderResponse.java</p>
 * <p>创建时间：2027/01/01 10:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record OrderResponse(Long orderId, String status, BigDecimal amount) {
}
