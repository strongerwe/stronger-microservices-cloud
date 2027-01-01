package example.mybatis;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 映射示例订单主表的一行
 *
 * <p>类型：record；源文件：Order.java</p>
 * <p>创建时间：2027/01/01 09:34</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
@TableName("demo_order")
public record Order(@TableId Long id, Long scopeId, String status, LocalDateTime createTime, BigDecimal amount) {
}
