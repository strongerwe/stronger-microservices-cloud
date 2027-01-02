package example.starter;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 提供标准查询和同条件的自定义 XML 分页查询
 *
 * <p>类型：interface；源文件：OrderMapper.java</p>
 * <p>创建时间：2027/01/02 11:59</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@Mapper
public interface OrderMapper extends BaseMapper<Order> {

    /**
     * 按服务端可见范围和状态查询订单，计数、排序与限行由分页插件生成。
     *
     * @param page    适配器创建的分页对象
     * @param scopeId 服务端确定的范围
     * @param status  订单状态原码
     * @return 当前页的订单及计数结果
     */
    IPage<Order> pageByScope(final IPage<Order> page, @Param("scopeId") final long scopeId,
                             @Param("status") final String status);
}
