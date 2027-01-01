package example.mybatis;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 同时提供标准查询和自定义 XML 查询的订单映射器
 *
 * <p>类型：interface；源文件：OrderMapper.java</p>
 * <p>创建时间：2027/01/01 09:34</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public interface OrderMapper extends BaseMapper<Order> {

    /**
     * @param page 由适配层创建的分页对象
     * @param params 原始订单条件，可为空
     * @return 当前页的可见订单
     */
    IPage<Order> selectOrderPage(final IPage<Order> page, @Param("params") final OrderQuery params);

    /**
     * @param ids 当前非空页的订单编号
     * @return 可见订单对应的全部明细
     */
    List<Item> selectItems(@Param("ids") final List<Long> ids);

    /**
     * 供订单页批量装配的明细编号及归属订单
     *
     * <p>类型：record；源文件：OrderMapper.java</p>
     * <p>创建时间：2027/01/01 09:34</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record Item(Long id, Long orderId) {
    }
}
