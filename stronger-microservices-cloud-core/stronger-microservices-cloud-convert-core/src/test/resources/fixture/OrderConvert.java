package fixture;

import io.stronger.convert.StrongerConvertConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 用于隔离编译测试的订单转换接口
 *
 * <p>类型：interface；源文件：OrderConvert.java</p>
 * <p>创建时间：2027/01/01 10:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
@Mapper(config = StrongerConvertConfig.class)
public interface OrderConvert {

    /**
     * 包含内部范围的持久化行
     *
     * <p>类型：record；源文件：OrderConvert.java</p>
     * <p>创建时间：2027/01/01 10:17</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record Order(long id, long scopeId, String status) {
    }

    /**
     * 仅公开订单号和状态的业务响应
     *
     * <p>类型：record；源文件：OrderConvert.java</p>
     * <p>创建时间：2027/01/01 10:17</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record Response(long orderId, String status) {
    }

    @Mapping(target = "orderId", source = "id")
    Response toResponse(final Order order);
}
