package example.dict;

import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.EnumDict;

/**
 * 声明订单编码来源，供 Jackson 追加模式直接使用
 *
 * <p>类型：class；源文件：OrderCodes.java</p>
 * <p>创建时间：2026/12/30 20:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public class OrderCodes {

    @EnumDict(OrderStatus.class)
    private final String status;

    @BizDict("channel")
    private final String channel;

    public OrderCodes(final String status, final String channel) {
        this.status = status;
        this.channel = channel;
    }

    public String getStatus() {
        return status;
    }

    public String getChannel() {
        return channel;
    }
}
