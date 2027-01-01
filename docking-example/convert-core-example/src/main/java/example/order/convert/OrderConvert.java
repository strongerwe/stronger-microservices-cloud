package example.order.convert;

import example.order.api.LabeledOrderResponse;
import example.order.api.OrderResponse;
import example.order.domain.Order;
import io.stronger.convert.StrongerConvertConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * 在应用层将订单行转换为独立的接口响应
 *
 * <p>类型：interface；源文件：OrderConvert.java</p>
 * <p>创建时间：2027/01/01 10:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
@Mapper(config = StrongerConvertConfig.class)
public interface OrderConvert {

    /**
     * @param order 已经完成可见性筛选的订单
     * @return 仅公开订单号、状态和金额的响应，输入为 null 时返回 null
     */
    @Mapping(target = "orderId", source = "id")
    OrderResponse toResponse(final Order order);

    /**
     * @param orders 按查询顺序排列的订单
     * @return 依次复用单行映射的结果，空列表和 null 各自保留
     */
    List<OrderResponse> toResponses(final List<Order> orders);

    /**
     * @param response 普通订单响应
     * @param statusLabel 应用层已批量查得的状态标签，未命中时为 null
     * @return 带标签的独立响应
     */
    LabeledOrderResponse withLabel(final OrderResponse response, final String statusLabel);
}
