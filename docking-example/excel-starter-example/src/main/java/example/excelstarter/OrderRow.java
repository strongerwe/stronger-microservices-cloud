package example.excelstarter;

import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelSheet;

import static io.stronger.excel.spring.annotation.ExcelDictMode.*;

/**
 * 同一份订单列声明用于空模板、导出和回读
 *
 * <p>类型：class；源文件：OrderRow.java</p>
 * <p>创建时间：2026/12/31 22:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@ExcelSheet("订单")
public class OrderRow {
    @ExcelColumn(value = "订单号", order = 1)
    private String orderNo;

    @ExcelColumn(value = "渠道", order = 2)
    @ExcelDict(type = "channel", mode = CHOICE)
    private String channel;

    @ExcelColumn(value = "状态", order = 3)
    @ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = OrderStatus.class)
    private String status;

    @ExcelColumn(value = "原渠道码", order = 4)
    @ExcelDict(type = "channel", mode = PAIR, labelHeader = "原渠道名")
    private String originalChannel;

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(final String orderNo) {
        this.orderNo = orderNo;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(final String channel) {
        this.channel = channel;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(final String status) {
        this.status = status;
    }

    public String getOriginalChannel() {
        return originalChannel;
    }

    public void setOriginalChannel(final String originalChannel) {
        this.originalChannel = originalChannel;
    }
}
