package io.stronger.mybatis.pagination;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.exception.InvalidPageRequestException;
import io.stronger.pagination.sort.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证分页回调、列映射、配置冲突和批次边界
 *
 * <p>类型：class；源文件：MybatisPlusPagesTest.java</p>
 * <p>创建时间：2027/01/01 09:30</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class MybatisPlusPagesTest {

    private static final PagePolicy POLICY = PagePolicy.byUniqueKey("id").allowSort("createdAt")
            .defaultSort("createdAt", Direction.DESC);
    private static final Map<String, String> COLUMNS = Map.of("createdAt", "create_time", "id", "order_id");
    private static final PageRequest<Object> REQUEST = new PageRequest<>(2L, 2, null, null, new Object());

    @Test
    void usesNewPagesAndReadsTheReturnedPage() {
        final var seen = new ArrayList<Page<Integer>>();
        for (int i = 0; i < 2; i++) {
            final var result = MybatisPlusPages.<Object, Integer>selectPage(REQUEST, POLICY, COLUMNS, (page, params) -> {
                seen.add(page);
                assertSame(REQUEST.params(), params);
                assertTrue(page.searchCount());
                assertEquals(2, page.getCurrent());
                assertEquals(2, page.getSize());
                assertEquals(2, page.offset());
                assertEquals(List.of("create_time", "order_id"),
                        page.orders().stream().map(order -> order.getColumn()).toList());
                assertTrue(page.orders().stream().noneMatch(order -> order.isAsc()));
                return new Page<Integer>(2, 2, 5).setRecords(List.of(103, 102));
            });
            assertEquals(new PageResult<>(2, 2, 5, List.of(103, 102)), result);
        }
        assertEquals(2, seen.size());
        assertNotSame(seen.getFirst(), seen.getLast());
    }

    @Test
    void passesNullConditionsAndUsesUniqueKeyOnlyOnce() {
        final var request = new PageRequest<>(null, null, "id", "ASC", null);
        final var result = MybatisPlusPages.selectPage(request, POLICY, COLUMNS, (page, params) -> {
            assertNull(params);
            assertEquals(1, page.orders().size());
            assertEquals("order_id", page.orders().getFirst().getColumn());
            assertTrue(page.orders().getFirst().isAsc());
            return page;
        });
        assertEquals(new PageResult<>(1, 10, 0, List.of()), result);
    }

    @Test
    void rejectsMissingOrBlankColumnsAndInvalidRequestsBeforeBothCallbacks() {
        for (final var mapping : List.of(Map.of("id", "id"), Map.of("createdAt", "create_time"),
                Map.of("id", " ", "createdAt", "create_time"))) {
            assertThrowsExactly(IllegalArgumentException.class, () ->
                    MybatisPlusPages.selectPage(REQUEST, POLICY, mapping, (page, q) -> fail()));
            assertThrowsExactly(IllegalArgumentException.class, () ->
                    MybatisPlusPages.selectBatch(REQUEST, POLICY, mapping, (page, q) -> fail()));
        }
        final var bad = new PageRequest<>(1L, 101, null, null, null);
        assertEquals("pageSize", assertThrows(InvalidPageRequestException.class, () ->
                MybatisPlusPages.selectPage(bad, POLICY, COLUMNS, (page, q) -> fail())).field());
        assertEquals("pageSize", assertThrows(InvalidPageRequestException.class, () ->
                MybatisPlusPages.selectBatch(bad, POLICY, COLUMNS, (page, q) -> fail())).field());
    }

    @Test
    void rejectsChangesToEitherPageAndCountMode() {
        assertThrows(IllegalStateException.class, () -> MybatisPlusPages.selectPage(REQUEST, POLICY, COLUMNS,
                (page, q) -> {
                    page.setCurrent(1);
                    return new Page<>(2, 2);
                }));
        assertThrows(IllegalStateException.class, () -> MybatisPlusPages.selectBatch(REQUEST, POLICY, COLUMNS,
                (page, q) -> new Page<>(2, 1, false)));
        assertThrows(IllegalStateException.class, () -> MybatisPlusPages.selectPage(REQUEST, POLICY, COLUMNS,
                (page, q) -> page.setSearchCount(false)));
        assertThrows(IllegalStateException.class, () -> MybatisPlusPages.selectBatch(REQUEST, POLICY, COLUMNS,
                (page, q) -> page.setSearchCount(true)));
    }

    @Test
    void propagatesFailuresWithoutRetryOrPartialResults() {
        final var failure = new IllegalStateException("query");
        final var calls = new AtomicInteger();
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                MybatisPlusPages.selectPage(REQUEST, POLICY, COLUMNS, (page, q) -> {
                    calls.incrementAndGet();
                    throw failure;
                })));
        assertEquals(1, calls.get());
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                MybatisPlusPages.selectBatch(REQUEST, POLICY, COLUMNS, (page, q) -> {
                    calls.incrementAndGet();
                    throw failure;
                })));
        assertEquals(2, calls.get());
        assertThrows(IllegalArgumentException.class, () ->
                MybatisPlusPages.selectPage(REQUEST, POLICY, COLUMNS, (page, q) -> null));
        assertThrows(IllegalArgumentException.class, () -> MybatisPlusPages.selectPage(REQUEST, POLICY, COLUMNS,
                (page, q) -> page.setTotal(5).setRecords(List.of(103))));
    }

    @Test
    void copiesOnlyTheBatchStructureAndNeverRequiresATotal() {
        final var row = new Object();
        final var records = new ArrayList<>(List.of(row));
        final var rows = MybatisPlusPages.selectBatch(REQUEST, POLICY, COLUMNS, (page, params) -> {
            assertSame(REQUEST.params(), params);
            assertFalse(page.searchCount());
            assertEquals(2, page.orders().size());
            return page.setRecords(records);
        });
        records.clear();
        assertSame(row, rows.getFirst());
        assertThrows(UnsupportedOperationException.class, rows::clear);
        assertTrue(MybatisPlusPages.selectBatch(REQUEST, POLICY, COLUMNS, (page, q) -> page).isEmpty());
    }

    @Test
    void rejectsUnboundedAndInvalidBatches() {
        for (final List<Integer> records : Arrays.asList(null, List.of(1, 2, 3), Arrays.asList(1, null))) {
            assertThrows(IllegalArgumentException.class, () -> MybatisPlusPages.<Object, Integer>selectBatch(
                    REQUEST, POLICY, COLUMNS, (page, q) -> page.setRecords(records)));
        }
    }
}
