package example.mybatis;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import io.stronger.mybatis.pagination.MybatisPlusPages;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.exception.InvalidPageRequestException;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核对两种 Mapper 的 SQL、订单排序、插件冲突与明细权限
 *
 * <p>类型：class；源文件：OrderQueryTest.java</p>
 * <p>创建时间：2027/01/01 09:36</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class OrderQueryTest {

    private static final OrderQuery PAID = new OrderQuery("01", null);
    private final SqlTrace trace = new SqlTrace();
    private final MybatisPlusInterceptor plugins = OrderDatabase.plugins(1);

    private SqlSessionFactory sessions() {
        return OrderDatabase.sessions(trace.observe(OrderDatabase.dataSource()), plugins);
    }

    private static PageRequest<OrderQuery> page(final long number) {
        return new PageRequest<>(number, 2, null, null, PAID);
    }

    @Test
    void standardAndXmlExecuteOneCountAndOneBoundedQueryEach() {
        try (final var session = sessions().openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            final var request = page(2);
            final var expected = new PageResult<>(2, 2, 5, List.of(103L, 102L));
            assertEquals(expected, orders.standard(request).map(Order::id));
            assertEquals(expected, orders.xml(request).map(Order::id));
            assertEquals(4, trace.calls.size());
            for (final int start : List.of(0, 2)) {
                final var count = trace.calls.get(start);
                final var rows = trace.calls.get(start + 1);
                assertTrue(count.sql.contains("count("));
                assertEquals(List.of("01"), count.parameters);
                for (final var call : List.of(count, rows)) {
                    assertTrue(call.sql.contains("scope_id = 1"), call::toString);
                    assertTrue(call.sql.contains("status = ?"), call::toString);
                }
                assertTrue(rows.sql.endsWith("order by create_time desc, id desc limit ? offset ?"), rows::toString);
                assertEquals(rows.sql.indexOf("limit "), rows.sql.lastIndexOf("limit "), rows::toString);
                assertEquals(List.of("01", 2L, 2L), rows.parameters);
                assertEquals(2, rows.rows);
            }
        }
    }

    @Test
    void keepsMaximumPageSizeAndAscendingTieBreaker() {
        try (final var session = sessions().openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            final var request = new PageRequest<>(1L, 100, "createdAt", "ASC", PAID);
            final var page = orders.xml(request);
            assertEquals(100, page.pageSize());
            assertEquals(List.of(101L, 102L, 103L, 104L, 105L), page.map(Order::id).items());
            final var rows = trace.calls.getLast();
            assertTrue(rows.sql.endsWith("order by create_time asc, id asc limit ?"), rows::toString);
            assertEquals(List.of("01", 100L), rows.parameters);
        }
    }

    @Test
    void nullQueryStillAppliesServerScope() {
        try (final var session = sessions().openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            final var request = new PageRequest<OrderQuery>(null, null, null, null, null);
            final var ids = List.of(107L, 105L, 104L, 103L, 102L, 101L);
            assertEquals(ids, orders.standard(request).map(Order::id).items());
            assertEquals(ids, orders.xml(request).map(Order::id).items());
        }
    }

    @Test
    void retainsOrderAndRejectsInvalidRequestsBeforeSql() {
        try (final var session = sessions().openSession()) {
            final var mapper = session.getMapper(OrderMapper.class);
            final var orders = new OrderRepository(mapper);
            for (final var mapping : List.of(Map.of("id", "id"), Map.of("createdAt", "create_time"),
                    Map.of("id", "id", "createdAt", " "))) {
                assertThrowsExactly(IllegalArgumentException.class, () ->
                        MybatisPlusPages.selectPage(page(1), OrderRepository.ORDERS, mapping, mapper::selectOrderPage));
                assertThrowsExactly(IllegalArgumentException.class, () ->
                        MybatisPlusPages.selectBatch(page(1), OrderRepository.ORDERS, mapping, mapper::selectOrderPage));
            }
            assertThrows(InvalidPageRequestException.class, () ->
                    orders.xml(new PageRequest<>(1L, 2, "create_time", "DESC", PAID)));
            assertThrows(InvalidPageRequestException.class, () ->
                    orders.batch(new PageRequest<>(1L, 101, null, null, PAID)));
            assertTrue(trace.calls.isEmpty());
            final var ids = new ArrayList<Long>();
            for (int n = 1; n <= 3; n++) {
                ids.addAll(orders.xml(page(n)).map(Order::id).items());
            }
            assertEquals(List.of(105L, 104L, 103L, 102L, 101L), ids);
            final var byId = new PageRequest<>(1L, 2, "id", "ASC", PAID);
            assertEquals(List.of(101L, 102L), orders.standard(byId).map(Order::id).items());
            final var rows = trace.calls.getLast();
            assertTrue(rows.sql.endsWith("order by id asc limit ?"), rows::toString);
        }
    }

    @Test
    void checksActualPluginOrderAndKeepsOutOfRangePage() {
        final var factory = sessions();
        assertEquals(List.of(plugins), factory.getConfiguration().getInterceptors());
        final var chain = plugins.getInterceptors();
        assertEquals(2, chain.size());
        assertInstanceOf(TenantLineInnerInterceptor.class, chain.getFirst());
        final var pagination = assertInstanceOf(PaginationInnerInterceptor.class, chain.getLast());
        assertFalse(pagination.isOverflow());
        assertEquals(100L, pagination.getMaxLimit());
        try (final var session = factory.openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            assertEquals(new PageResult<>(4, 2, 5, List.of()), orders.xml(page(4)));
            assertEquals(1, trace.calls.size());
            assertTrue(trace.calls.getFirst().sql.contains("count("));
        }
    }

    @Test
    void rejectsPaginationPluginRewritingTheRequestedPosition() {
        final var pagination = (PaginationInnerInterceptor) plugins.getInterceptors().getLast();
        pagination.setOverflow(true);
        try (final var session = sessions().openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            assertThrows(IllegalStateException.class, () -> orders.xml(page(4)));
            assertEquals(List.of("01", 2L), trace.calls.getLast().parameters);
            pagination.setOverflow(false);
            pagination.setMaxLimit(1L);
            assertThrows(IllegalStateException.class, () -> orders.standard(page(1)));
            assertEquals(1, trace.calls.getLast().rows);
        }
    }

    @Test
    void missingPluginReallyFetchesAllMatchingRows() {
        final var scopeOnly = new MybatisPlusInterceptor();
        scopeOnly.addInnerInterceptor(plugins.getInterceptors().getFirst());
        final var factory = OrderDatabase.sessions(trace.observe(OrderDatabase.dataSource()), scopeOnly);
        try (final var session = factory.openSession()) {
            final var orders = new OrderRepository(session.getMapper(OrderMapper.class));
            assertThrows(IllegalArgumentException.class, () -> orders.xml(page(2)));
            assertThrows(IllegalArgumentException.class, () -> orders.batch(page(2)));
            assertEquals(2, trace.calls.size());
            for (final var call : trace.calls) {
                assertFalse(call.sql.contains("limit"));
                assertEquals(5, call.rows);
            }
        }
    }

    @Test
    void countsOrdersAndLoadsOnlyCurrentPageDetails() {
        try (final var session = sessions().openSession()) {
            final var mapper = session.getMapper(OrderMapper.class);
            final var orders = new OrderRepository(mapper);
            final var ids = new ArrayList<Long>();
            for (int n = 1; n <= 4; n++) {
                trace.calls.clear();
                final var result = orders.withItems(page(n));
                assertEquals(5, result.total());
                assertEquals(n == 4 ? 1 : 3, trace.calls.size());
                final var count = trace.calls.getFirst();
                assertTrue(count.sql.contains("count("));
                for (final var call : trace.calls) {
                    assertTrue(call.sql.contains("scope_id = 1"), call::toString);
                    if (!call.sql.contains("demo_order_item")) {
                        assertTrue(call.sql.contains("status = ?"));
                        assertEquals("01", call.parameters.getFirst());
                    }
                }
                if (n < 4) {
                    final var pageIds = result.map(OrderRepository.Details::id).items();
                    final var details = trace.calls.getLast();
                    assertTrue(details.sql.contains("demo_order_item"));
                    assertEquals(pageIds, details.parameters);
                    ids.addAll(pageIds);
                }
                if (n == 2) {
                    assertEquals(List.of(new OrderMapper.Item(31L, 103L), new OrderMapper.Item(32L, 103L)),
                            result.items().getFirst().items());
                    assertEquals(List.of(new OrderMapper.Item(21L, 102L)), result.items().getLast().items());
                }
            }
            assertEquals(List.of(105L, 104L, 103L, 102L, 101L), ids);
            assertTrue(mapper.selectItems(List.of(106L)).isEmpty());
        }
    }
}
