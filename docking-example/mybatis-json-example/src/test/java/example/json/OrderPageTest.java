package example.json;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.stronger.pagination.PageResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核对分页后的实际 JDBC 执行、响应范围与序列化后的元素类型
 *
 * <p>类型：class；源文件：OrderPageTest.java</p>
 * <p>创建时间：2027/01/02 00:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class OrderPageTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void executesThreeStatementsPerPage(final boolean xml) throws Exception {
        final var trace = new SqlTrace();
        final var source = OrderDatabase.source();
        final PageResult<OrderResponse> page;
        try (final var connection = source.getConnection()) {
            OrderDatabase.initialize(connection);
            final var sessions = OrderDatabase.sessions(trace.observe(source));
            try (final var session = sessions.openSession()) {
                page = MybatisJsonExample.page(session.getMapper(OrderMapper.class), 1L, xml);
            }
        }
        assertEquals(3, trace.calls.size());
        final var count = trace.calls.get(0);
        final var data = trace.calls.get(1);
        final var labels = trace.calls.get(2);
        assertTrue(count.sql.contains("count(") && count.sql.contains("scope_id"), count::toString);
        assertEquals(List.of(1L), count.parameters);
        assertEquals(1, count.rows);
        assertTrue(data.sql.contains("scope_id") && data.sql.contains("order by id desc")
                && data.sql.contains("limit"), data::toString);
        assertEquals(List.of(1L, 100L), data.parameters);
        assertEquals(100, data.rows);
        assertTrue(labels.sql.contains("demo_status") && labels.sql.contains("scope_id"), labels::toString);
        assertEquals(6, labels.parameters.size());
        assertEquals(1L, labels.parameters.getFirst());
        assertEquals(Set.of("01", "02", "03", "04", "05"), Set.copyOf(labels.parameters.subList(1, 6)));
        assertEquals(5, labels.rows);

        assertEquals(100L, page.total());
        assertEquals(1L, page.pageNo());
        assertEquals(100, page.pageSize());
        assertEquals(100, page.items().size());
        final var json = new ObjectMapper();
        final var once = json.writeValueAsString(page);
        assertEquals(once, json.writeValueAsString(page));
        assertEquals(3, trace.calls.size());
        final var items = json.readTree(once).get("items");
        final var titles = List.of("待支付", "已支付", "已发货", "已完成", "已取消");
        for (int index = 0; index < 100; index++) {
            final long id = 100L - index;
            final int status = (int) ((id - 1) % 5);
            final var expected = new OrderResponse(id, "0" + (status + 1), titles.get(status),
                    List.of("01", "a,b", "01", ""), List.of(id, 7L));
            assertEquals(expected, page.items().get(index));
            final var item = items.get(index);
            assertEquals(5, item.size());
            assertEquals(id, item.get("orderId").longValue());
            assertEquals(expected.status(), item.get("status").textValue());
            assertEquals(expected.statusLabel(), item.get("statusLabel").textValue());
            assertEquals(json.valueToTree(expected.tags()), item.get("tags"));
            assertTrue(item.get("reviewerIds").get(0).isIntegralNumber());
            assertEquals(id, item.get("reviewerIds").get(0).longValue());
            assertEquals(7L, item.get("reviewerIds").get(1).longValue());
        }
    }
}
