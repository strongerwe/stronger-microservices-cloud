package example.json;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 演示标准订单映射与按列声明处理器的 XML 查询
 *
 * <p>类型：interface；源文件：OrderMapper.java</p>
 * <p>创建时间：2027/01/02 00:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public interface OrderMapper extends BaseMapper<OrderRow> {

    /**
     * @param id 订单主键
     * @param scopeId 服务端确定的可见范围
     * @return 指定范围内的订单
     */
    OrderRow find(@Param("id") final long id, @Param("scopeId") final long scopeId);

    /**
     * @param row 已核对范围和主键的订单，两个列表传 null 时明确清空对应列
     * @return 更新行数
     */
    int replaceLists(final OrderRow row);

    /**
     * @param page 适配层创建的分页对象
     * @param scopeId 服务端确定的可见范围
     * @return 指定范围内的订单页
     */
    IPage<OrderRow> pageByScope(final IPage<OrderRow> page, @Param("scopeId") final long scopeId);

    /**
     * @param scopeId 订单所在的可见范围
     * @param codes 整页去重后的非空状态编码列表
     * @return 当前范围内命中的状态及标签
     */
    List<Status> statuses(@Param("scopeId") final long scopeId, @Param("codes") final List<String> codes);

    /**
     * 当前可见范围内的状态字典条目
     *
     * <p>类型：record；源文件：OrderMapper.java</p>
     * <p>创建时间：2027/01/02 00:05</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    record Status(String code, String title) {
    }
}
