package example.starter;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 映射分页示例中一笔订单的编号、可见范围和状态
 *
 * <p>类型：record；源文件：Order.java</p>
 * <p>创建时间：2027/01/02 11:59</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@TableName("demo_order")
public record Order(@TableId Long id, Long scopeId, String status) {
}
