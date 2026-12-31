package io.stronger.dict.fixture;

import io.stronger.dict.DictEnum;
import io.stronger.dict.annotation.SystemDict;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 提供可统计索引初始化次数的订单状态
 *
 * <p>类型：enum；源文件：OrderStatus.java</p>
 * <p>创建时间：2026/12/30 20:22</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@SystemDict("sys.order_status")
public enum OrderStatus implements DictEnum {
    PENDING("0", "待支付"), PAID("01", "已支付"), CANCELLED("1", "已取消");

    public static final AtomicInteger READS = new AtomicInteger();
    private final String code;
    private final String label;

    OrderStatus(final String code, final String label) {
        this.code = code;
        this.label = label;
    }

    @Override
    public String getCode() {
        READS.incrementAndGet();
        return code;
    }

    @Override
    public String getLabel() {
        return label;
    }
}
