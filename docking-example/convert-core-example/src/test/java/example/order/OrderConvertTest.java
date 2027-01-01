package example.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import example.order.api.OrderResponse;
import example.order.convert.OrderConvert;
import example.order.domain.Order;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证订单详情与普通列表只返回约定的公开字段
 *
 * <p>类型：class；源文件：OrderConvertTest.java</p>
 * <p>创建时间：2027/01/01 10:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class OrderConvertTest {

    private final OrderConvert converter = Mappers.getMapper(OrderConvert.class);
    private final ObjectMapper json = new ObjectMapper();
    private final Order first = new Order(103L, 7L, "01", LocalDateTime.of(2027, 1, 1, 10, 0),
            new BigDecimal("30.00"));

    @Test
    void exposesOnlyPublicFieldsAndKeepsTheAmount() throws Exception {
        final var response = converter.toResponse(first);
        assertEquals(new OrderResponse(103L, "01", new BigDecimal("30.00")), response);
        assertEquals(json.readTree("""
                {"orderId":103,"status":"01","amount":30.00}
                """), json.readTree(json.writeValueAsBytes(response)));
        assertNull(converter.toResponse(null));
    }

    @Test
    void reusesDetailMappingWithoutChangingTheInput() {
        final var second = new Order(102L, 7L, "02", first.createTime(), new BigDecimal("20.00"));
        final var orders = List.of(first, second);
        final var responses = converter.toResponses(orders);
        assertEquals(List.of(converter.toResponse(first), converter.toResponse(second)), responses);
        assertEquals(List.of(103L, 102L), responses.stream().map(OrderResponse::orderId).toList());
        assertEquals(List.of(first, second), orders);
        assertTrue(converter.toResponses(List.of()).isEmpty());
        assertNull(converter.toResponses(null));
    }
}
