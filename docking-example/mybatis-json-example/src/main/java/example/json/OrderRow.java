package example.json;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.stronger.mybatis.json.LongListJsonTypeHandler;
import io.stronger.mybatis.json.StringListJsonTypeHandler;

import java.util.List;

/**
 * 展示同一订单中两种列表、普通文本和宿主自定义列的显式映射
 *
 * <p>类型：class；源文件：OrderRow.java</p>
 * <p>创建时间：2027/01/02 00:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@TableName(value = "demo_order", autoResultMap = true)
public class OrderRow {

    @TableId(type = IdType.INPUT)
    public Long id;
    public Long scopeId;
    public String status;

    @TableField(value = "tags", typeHandler = StringListJsonTypeHandler.class)
    public List<String> tags;

    @TableField(value = "reviewer_ids", typeHandler = LongListJsonTypeHandler.class)
    public List<Long> reviewerIds;

    public String note;

    @TableField(value = "host_tags", typeHandler = HostTagHandler.class)
    public String hostTags;
}
