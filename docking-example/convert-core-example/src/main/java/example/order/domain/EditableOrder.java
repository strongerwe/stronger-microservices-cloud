package example.order.domain;

import java.time.LocalDateTime;

/**
 * 演示内存中的订单写入目标，标识、权限和审计字段由服务端维护
 *
 * <p>类型：class；源文件：EditableOrder.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class EditableOrder {

    public Long id;
    public Long scopeId;
    public boolean deleted;
    public LocalDateTime createTime;
    public LocalDateTime updateTime;
    public String note;
}
