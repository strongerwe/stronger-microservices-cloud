package example.order.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模拟仓储返回的订单行，包含内部可见范围和创建时间
 *
 * <p>类型：record；源文件：Order.java</p>
 * <p>创建时间：2027/01/01 10:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record Order(Long id, Long scopeId, String status, LocalDateTime createTime, BigDecimal amount) {
}
