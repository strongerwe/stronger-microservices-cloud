package example.exceldict;

import io.stronger.dict.DictEnum;
import io.stronger.excel.dict.ExcelDictSchema;

import static io.stronger.excel.dict.DictSource.business;
import static io.stronger.excel.dict.DictSource.system;

/**
 * 将三种字典列绑定到订单的字符串编码
 *
 * <p>类型：class；源文件：OrderRow.java</p>
 * <p>创建时间：2026/12/31 17:54</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class OrderRow {

    static final ExcelDictSchema<OrderRow> SCHEMA = ExcelDictSchema.bean("订单", OrderRow::new)
            .text("订单号", r -> r.id, (r, v) -> r.id = v)
            .choice("渠道", business("channel"), r -> r.channel, (r, v) -> r.channel = v)
            .label("状态", system("sys.order_status", Status.class), r -> r.status, (r, v) -> r.status = v)
            .pair("原渠道码", "原渠道名", business("channel"), r -> r.original, (r, v) -> r.original = v)
            .build();

    String id;
    String channel;
    String status;
    String original;

    OrderRow() {
    }

    OrderRow(final String id, final String channel) {
        this.id = id;
        this.channel = channel;
        this.status = Status.PAID.getCode();
        this.original = "01";
    }

    /**
     * 由应用发布维护的订单状态
     *
     * <p>类型：enum；源文件：OrderRow.java</p>
     * <p>创建时间：2026/12/31 17:54</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Status implements DictEnum {
        PENDING("01", "待支付"), PAID("02", "已支付");

        private final String code;
        private final String label;

        Status(final String code, final String label) {
            this.code = code;
            this.label = label;
        }

        public String getCode() {
            return code;
        }

        public String getLabel() {
            return label;
        }
    }
}
