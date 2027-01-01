package example.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import example.order.api.CreateOrderRequest;
import example.order.api.OrderPatchRequest;
import example.order.convert.OrderWriteConvert;
import example.order.domain.EditableOrder;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证写入规则保留服务端字段并区分空引用与空字符串
 *
 * <p>类型：class；源文件：OrderWriteConvertTest.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class OrderWriteConvertTest {

    private final OrderWriteConvert converter = Mappers.getMapper(OrderWriteConvert.class);

    @Test
    void createsAnOrderWithOnlyTheAllowedNote() {
        final var created = converter.create(new CreateOrderRequest("无需发票"));
        assertEquals("无需发票", created.note);
        assertNull(created.id);
        assertNull(created.scopeId);
        assertFalse(created.deleted);
        assertNull(created.createTime);
        assertNull(created.updateTime);
    }

    @Test
    void updatesTheExistingOrderOnlyForANonNullNote() throws Exception {
        final var order = new EditableOrder();
        order.id = 103L;
        order.scopeId = 7L;
        order.createTime = LocalDateTime.of(2027, 1, 1, 9, 0);
        order.updateTime = order.createTime.plusHours(1);
        order.note = "原备注";

        final var json = new ObjectMapper();
        checkPatch(order, json.readValue("{}", OrderPatchRequest.class), "原备注");
        checkPatch(order, json.readValue("{\"note\":null}", OrderPatchRequest.class), "原备注");
        checkPatch(order, new OrderPatchRequest("修改后"), "修改后");
        checkPatch(order, new OrderPatchRequest(""), "");
    }

    /**
     * @param order 已有订单
     * @param request 本次局部更新请求
     * @param expected 更新后的预期备注
     */
    private void checkPatch(final EditableOrder order, final OrderPatchRequest request, final String expected) {
        converter.patch(request, order);
        assertEquals(expected, order.note);
        assertEquals(103L, order.id);
        assertEquals(7L, order.scopeId);
        assertFalse(order.deleted);
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), order.createTime);
        assertEquals(LocalDateTime.of(2027, 1, 1, 10, 0), order.updateTime);
    }
}
