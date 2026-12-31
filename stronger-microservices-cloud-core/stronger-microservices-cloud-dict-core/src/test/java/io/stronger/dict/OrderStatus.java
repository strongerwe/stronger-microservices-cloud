package io.stronger.dict;

/**
 * 作为批量解析样例的固定订单状态
 *
 * <p>类型：enum；源文件：OrderStatus.java</p>
 * <p>创建时间：2026/12/30 19:10</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
enum OrderStatus implements DictEnum {
    PENDING("0", "待支付"),
    PAID("01", "已支付"),
    CANCELLED("1", "已取消");

    private final String code;
    private final String label;

    OrderStatus(final String code, final String label) {
        this.code = code;
        this.label = label;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getLabel() {
        return label;
    }
}
