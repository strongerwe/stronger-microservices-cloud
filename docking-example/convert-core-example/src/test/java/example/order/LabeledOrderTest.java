package example.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import example.order.convert.OrderConvert;
import example.order.domain.Order;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;
import io.stronger.pagination.PageResult;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证一页只查一次字典，未知码保留且序列化不会再次取数
 *
 * <p>类型：class；源文件：LabeledOrderTest.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class LabeledOrderTest {

    @Test
    void resolvesFiveKeysOnceBeforeMappingOneHundredOrders() throws Exception {
        final var batches = new ArrayList<Set<DictKey>>();
        final var labels = Map.of(new DictKey("status", "01"), "已支付", new DictKey("status", "02"), "已取消",
                new DictKey("status", "03"), "待付款", new DictKey("status", "04"), "已完成");
        final var resolver = new DictResolver(keys -> {
            batches.add(keys);
            return labels;
        });
        final var sample = ConvertExample.orders().items().getFirst();
        final var orders = IntStream.range(0, 100)
                .mapToObj(i -> new Order(100L - i, 7L, "0" + (i % 5 + 1), sample.createTime(), sample.amount()))
                .toList();
        final var converter = Mappers.getMapper(OrderConvert.class);
        final var page = ConvertExample.withLabels(new PageResult<>(1, 100, 100, orders), resolver, converter);
        assertEquals(List.of(Set.of(new DictKey("status", "01"), new DictKey("status", "02"),
                new DictKey("status", "03"), new DictKey("status", "04"), new DictKey("status", "05"))), batches);
        for (int i = 0; i < orders.size(); i++) {
            final var original = orders.get(i);
            final var row = page.items().get(i);
            assertEquals(original.id(), row.orderId());
            assertEquals(original.status(), row.status());
            assertEquals(original.amount(), row.amount());
            assertEquals(labels.get(new DictKey("status", original.status())), row.statusLabel());
        }

        final var json = new ObjectMapper();
        final var first = json.writeValueAsString(page);
        assertEquals(first, json.writeValueAsString(page));
        assertTrue(json.readTree(first).get("items").get(4).get("statusLabel").isNull());
        assertEquals(3, json.valueToTree(converter.toResponse(sample)).size());
        assertEquals(1, batches.size());

        final var empty = new PageResult<Order>(2, 100, 100, List.of());
        assertTrue(ConvertExample.withLabels(empty, resolver, converter).items().isEmpty());
        assertEquals(1, batches.size());
    }
}
