package example.order.convert;

import example.order.api.CreateOrderRequest;
import example.order.api.OrderPatchRequest;
import example.order.domain.EditableOrder;
import io.stronger.convert.StrongerConvertConfig;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

/**
 * 分别声明订单新增和局部更新允许写入的字段
 *
 * <p>类型：interface；源文件：OrderWriteConvert.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
@Mapper(config = StrongerConvertConfig.class)
public interface OrderWriteConvert {

    /**
     * @param request 已通过业务校验的新增请求
     * @return 仅填入备注的新订单，其他字段由服务端设置
     */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "note", source = "note")
    EditableOrder create(final CreateOrderRequest request);

    /**
     * 只写入非 null 的备注，空字符串是否允许由业务方校验。
     *
     * @param request 局部更新请求
     * @param target 已加载并完成权限检查的可变订单
     */
    @BeanMapping(ignoreByDefault = true,
            nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "note", source = "note")
    void patch(final OrderPatchRequest request, @MappingTarget final EditableOrder target);
}
