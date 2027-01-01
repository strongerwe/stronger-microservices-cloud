package example.json;

import io.stronger.convert.StrongerConvertConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 将已完成字段映射的订单及批量查询得到的标签转换为响应
 *
 * <p>类型：interface；源文件：OrderConvert.java</p>
 * <p>创建时间：2027/01/02 00:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@Mapper(config = StrongerConvertConfig.class)
public interface OrderConvert {

    /**
     * @param row 可见订单行
     * @param statusLabel 按页查得的状态标签，未命中时为 null
     * @return 不含范围和内部字段的独立响应
     */
    @Mapping(target = "orderId", source = "row.id")
    @Mapping(target = "statusLabel", source = "statusLabel")
    OrderResponse toResponse(final OrderRow row, final String statusLabel);
}
