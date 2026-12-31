package example.excelstarter;

import io.stronger.dict.DictEnum;

/**
 * 提供本地订单状态字典
 *
 * <p>类型：enum；源文件：OrderStatus.java</p>
 * <p>创建时间：2026/12/31 22:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public enum OrderStatus implements DictEnum {
    PAID;

    @Override
    public String getCode() {
        return "01";
    }

    @Override
    public String getLabel() {
        return "已支付";
    }
}
