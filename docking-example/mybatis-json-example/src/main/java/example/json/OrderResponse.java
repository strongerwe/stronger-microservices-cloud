package example.json;

import java.util.List;

/**
 * 只向调用方公开订单号、原始状态及标签和两个列表
 *
 * <p>类型：record；源文件：OrderResponse.java</p>
 * <p>创建时间：2027/01/02 00:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public record OrderResponse(Long orderId, String status, String statusLabel,
                            List<String> tags, List<Long> reviewerIds) {
}
