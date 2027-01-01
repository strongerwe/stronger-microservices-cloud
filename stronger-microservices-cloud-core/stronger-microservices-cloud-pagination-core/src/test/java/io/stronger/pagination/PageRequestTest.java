package io.stronger.pagination;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.stronger.pagination.exception.InvalidPageRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证消费应用绑定泛型请求后仍能取得原始查询条件
 *
 * <p>类型：class；源文件：PageRequestTest.java</p>
 * <p>创建时间：2027/01/01 00:36</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class PageRequestTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final PagePolicy POLICY = PagePolicy.byUniqueKey("id");

    @Test
    void preservesTypedQueriesAndExplicitZero() throws Exception {
        final var order = JSON.readValue("""
                {"pageNo":2,"pageSize":2,"params":{"status":"01"}}
                """, new TypeReference<PageRequest<OrderQuery>>() {});
        final var product = JSON.readValue("""
                {"params":{"categoryId":42}}
                """, new TypeReference<PageRequest<ProductQuery>>() {});
        final var status = order.params();
        final var category = product.params();
        assertEquals(2, POLICY.resolve(order).offset());
        assertEquals(0, POLICY.resolve(product).offset());
        assertEquals(new OrderQuery("01"), order.params());
        assertEquals(new ProductQuery(42), product.params());
        assertSame(status, order.params());
        assertSame(category, product.params());
        assertNull(product.pageNo());
        assertNull(product.pageSize());

        final var zero = JSON.readValue("""
                {"pageSize":0}
                """, new TypeReference<PageRequest<ProductQuery>>() {});
        assertEquals("pageSize", assertThrows(InvalidPageRequestException.class, () -> POLICY.resolve(zero)).field());
    }

    @Test
    void neverCreatesMissingBusinessConditions() throws Exception {
        for (final String body : new String[]{"{}", "{\"params\":null}"}) {
            final var request = JSON.readValue(body, new TypeReference<PageRequest<OrderQuery>>() {});
            assertNull(request.params());
            assertEquals(10, POLICY.resolve(request).pageSize());
            assertNull(request.params());
        }
    }

    /**
     * 按状态筛选订单
     *
     * <p>类型：record；源文件：PageRequestTest.java</p>
     * <p>创建时间：2027/01/01 00:36</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    private record OrderQuery(String status) {
    }

    /**
     * 按分类筛选商品
     *
     * <p>类型：record；源文件：PageRequestTest.java</p>
     * <p>创建时间：2027/01/01 00:36</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    private record ProductQuery(long categoryId) {
    }
}
