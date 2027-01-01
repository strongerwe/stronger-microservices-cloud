package example.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import example.order.api.OrderResponse;
import example.order.convert.OrderConvert;
import example.order.domain.Order;
import io.stronger.pagination.PageResult;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核对逐行映射保留分页元数据、只读列表和原异常
 *
 * <p>类型：class；源文件：PageConversionTest.java</p>
 * <p>创建时间：2027/01/01 10:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class PageConversionTest {

    private final OrderConvert converter = Mappers.getMapper(OrderConvert.class);

    @Test
    void mapsEachRowOnceAndSkipsEmptyPages() throws Exception {
        final var calls = new ArrayList<Long>();
        final Function<Order, OrderResponse> mapRow = order -> {
            calls.add(order.id());
            return converter.toResponse(order);
        };
        final var page = ConvertExample.orders().map(mapRow);
        assertEquals(List.of(103L, 102L), calls);
        final var json = new ObjectMapper();
        assertEquals(json.readTree("""
                {"pageNo":2,"pageSize":2,"total":5,"items":[
                  {"orderId":103,"status":"01","amount":30.00},
                  {"orderId":102,"status":"02","amount":20.00}]}
                """), json.readTree(json.writeValueAsBytes(page)));
        assertThrows(UnsupportedOperationException.class, () -> page.items().clear());

        calls.clear();
        final var empty = new PageResult<Order>(4, 2, 5, List.of());
        assertEquals(new PageResult<OrderResponse>(4, 2, 5, List.of()), empty.map(mapRow));
        assertTrue(calls.isEmpty());
    }

    @Test
    void propagatesTheSameExceptionAndStopsAtTheFailedRow() {
        final var rows = ConvertExample.orders().items();
        final var third = new Order(101L, 7L, "03", rows.getLast().createTime(), rows.getLast().amount());
        final var page = new PageResult<>(1, 3, 3, List.of(rows.getFirst(), rows.getLast(), third));
        final var calls = new ArrayList<Long>();
        final var failure = new IllegalArgumentException("第二行转换失败");
        final var actual = assertThrows(IllegalArgumentException.class, () -> page.map(order -> {
            calls.add(order.id());
            if (order.id() == 102L) {
                throw failure;
            }
            return converter.toResponse(order);
        }));
        assertSame(failure, actual);
        assertEquals(List.of(103L, 102L), calls);
    }
}
