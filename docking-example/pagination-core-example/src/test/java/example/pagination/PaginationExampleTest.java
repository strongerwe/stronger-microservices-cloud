package example.pagination;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.exception.InvalidPageRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 从消费方验证筛选分页、整页字典查询和重复序列化
 *
 * <p>类型：class；源文件：PaginationExampleTest.java</p>
 * <p>创建时间：2027/01/01 00:40</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class PaginationExampleTest {

    @Test
    void filtersBeforeSortingAndSlicing() {
        final var repository = new OrderRepository(List.of(
                new Order(103, 1, "01", "02"), new Order(106, 2, "02", "01"),
                new Order(102, 1, "01", "01"), new Order(105, 1, "01", "02"),
                new Order(101, 1, "01", "01"), new Order(104, 1, "01", "02")));
        final var query = new OrderQuery("01");
        final var resolver = new DictResolver(keys -> java.util.Map.of());
        final var page = PaginationExample.query(new PageRequest<>(2L, 2, null, null, query), repository, resolver);
        assertEquals(List.of(103, 102), page.items().stream().map(PaginationExample.OrderView::id).toList());
        assertEquals(5, page.total());
        final var beyond = PaginationExample.query(new PageRequest<>(4L, 2, null, null, query), repository, resolver);
        assertTrue(beyond.items().isEmpty());
        assertEquals(4, beyond.pageNo());
        assertEquals(5, beyond.total());
        assertEquals(2, repository.countQueries());
    }

    @Test
    void rejectsInvalidRequestsBeforeCallingTheRepository() {
        final var repository = new OrderRepository(List.of());
        final var resolver = new DictResolver(keys -> fail("非法请求不应读取字典"));
        final var invalid = new PageRequest<OrderQuery>(1L, -1, null, null, null);
        assertThrows(InvalidPageRequestException.class, () -> PaginationExample.query(invalid, repository, resolver));
        assertEquals(0, repository.countQueries());
    }

    @Test
    void resolvesFiveKeysOnceForOneHundredOrders() throws Exception {
        final var orders = IntStream.rangeClosed(1, 100)
                .mapToObj(id -> new Order(id, 1, "0" + (id % 3), "0" + (id % 2))).toList();
        final var repository = new OrderRepository(orders);
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(keys -> {
            calls.incrementAndGet();
            assertEquals(Set.of(new DictKey("status", "00"), new DictKey("status", "01"),
                    new DictKey("status", "02"), new DictKey("channel", "00"),
                    new DictKey("channel", "01")), keys);
            return keys.stream().collect(Collectors.toMap(key -> key, key -> key.type() + key.code()));
        });
        final var page = PaginationExample.query(new PageRequest<>(1L, 100, "id", "ASC", null), repository, resolver);
        assertEquals(1, calls.get());
        final var json = new ObjectMapper();
        for (int pass = 0; pass < 2; pass++) {
            final var tree = json.readTree(json.writeValueAsBytes(page));
            assertEquals(4, tree.size());
            assertEquals(1, tree.get("pageNo").asLong());
            assertEquals(100, tree.get("pageSize").asInt());
            assertEquals(100, tree.get("total").asLong());
            final var items = tree.get("items");
            assertEquals(100, items.size());
            for (int i = 0; i < orders.size(); i++) {
                final var row = items.get(i);
                final var original = orders.get(i);
                assertEquals(original.id(), row.get("id").asInt());
                assertEquals(original.status(), row.get("status").asText());
                assertEquals(original.channel(), row.get("channel").asText());
                assertEquals("status" + original.status(), row.get("statusLabel").asText());
                assertEquals("channel" + original.channel(), row.get("channelLabel").asText());
            }
        }
        final var empty = PaginationExample.query(new PageRequest<>(2L, 100, null, null, null), repository, resolver);
        assertTrue(empty.items().isEmpty());
        assertEquals(1, calls.get());
    }
}
