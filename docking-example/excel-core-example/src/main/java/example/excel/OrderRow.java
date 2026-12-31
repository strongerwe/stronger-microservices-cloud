package example.excel;

import io.stronger.excel.ExcelSchema;

/**
 * 按列保留订单的原始编码和用于展示的字典标签
 *
 * <p>类型：class；源文件：OrderRow.java</p>
 * <p>创建时间：2026/12/31 16:06</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class OrderRow {

    static final ExcelSchema<OrderRow> SCHEMA = ExcelSchema.bean("订单", OrderRow::new)
            .text("订单号", row -> row.orderNo, (row, value) -> row.orderNo = value)
            .integer("数量", row -> row.quantity, (row, value) -> row.quantity = value)
            .text("状态码", row -> row.status, (row, value) -> row.status = value)
            .text("状态", row -> row.statusLabel, (row, value) -> row.statusLabel = value)
            .text("渠道码", row -> row.channel, (row, value) -> row.channel = value)
            .text("渠道", row -> row.channelLabel, (row, value) -> row.channelLabel = value)
            .build();

    String orderNo;
    Integer quantity;
    String status;
    String statusLabel;
    String channel;
    String channelLabel;
}
