package example.order;

import example.order.api.LabeledOrderResponse;
import example.order.convert.OrderConvert;
import example.order.domain.Order;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;
import io.stronger.pagination.PageResult;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 演示在应用层复用订单详情、列表与分页的转换规则
 *
 * <p>类型：class；源文件：ConvertExample.java</p>
 * <p>创建时间：2027/01/01 10:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class ConvertExample {

    private ConvertExample() {
    }

    /**
     * 使用普通 Java 方式获取编译时生成的实现。
     *
     * @param args 无需传入参数
     */
    public static void main(final String[] args) {
        final var converter = Mappers.getMapper(OrderConvert.class);
        final var page = orders();
        System.out.println("detail = " + converter.toResponse(page.items().getFirst()));
        System.out.println("list = " + converter.toResponses(page.items()));
        System.out.println("page = " + page.map(converter::toResponse));

        final var statuses = Map.of(new DictKey("status", "01"), "已支付");
        final var resolver = new DictResolver(keys -> keys.stream().filter(statuses::containsKey)
                .collect(Collectors.toMap(key -> key, statuses::get)));
        System.out.println("labels = " + withLabels(page, resolver, converter));
    }

    /**
     * 先整页解析，再逐行查内存中的标签。
     *
     * @param page 仓储返回的订单页
     * @param resolver 负责去重并批量读取字典的解析器
     * @param converter 订单响应转换器
     * @return 包含原始状态码及可空标签的订单页
     */
    static PageResult<LabeledOrderResponse> withLabels(final PageResult<Order> page,
                                                        final DictResolver resolver, final OrderConvert converter) {
        final var keys = page.items().stream().map(order -> new DictKey("status", order.status())).toList();
        final var labels = resolver.resolve(keys);
        return page.map(order -> converter.withLabel(converter.toResponse(order),
                labels.get(new DictKey("status", order.status()))));
    }

    /** @return 模拟仓储按权限过滤并排序后返回的第 2 页 */
    static PageResult<Order> orders() {
        final var time = LocalDateTime.of(2027, 1, 1, 10, 0);
        return new PageResult<>(2, 2, 5, List.of(
                new Order(103L, 7L, "01", time, new BigDecimal("30.00")),
                new Order(102L, 7L, "02", time.minusMinutes(1), new BigDecimal("20.00"))));
    }
}
