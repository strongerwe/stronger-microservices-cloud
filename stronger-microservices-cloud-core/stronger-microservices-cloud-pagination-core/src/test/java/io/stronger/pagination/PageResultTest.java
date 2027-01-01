package io.stronger.pagination;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证精确计数、页边界、列表隔离与映射失败时的行为
 *
 * <p>类型：class；源文件：PageResultTest.java</p>
 * <p>创建时间：2027/01/01 00:37</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class PageResultTest {

    private static final PagePolicy POLICY = PagePolicy.byUniqueKey("id");

    private static PageSpec page(final long no) {
        return POLICY.resolve(new PageRequest<>(no, 2, null, null, null));
    }

    @Test
    void keepsEmptyLastAndOutOfRangePositions() {
        final var empty = PageResult.of(page(1), 0, List.of());
        final var last = PageResult.of(page(3), 5, List.of(101));
        final var beyond = PageResult.of(page(4), 5, List.of());
        assertEquals(new PageResult<>(1, 2, 0, List.of()), empty);
        assertEquals(0, empty.totalPages());
        assertFalse(empty.hasNext());
        assertEquals(new PageResult<>(3, 2, 5, List.of(101)), last);
        assertEquals(new PageResult<>(4, 2, 5, List.of()), beyond);
        assertEquals(3, last.totalPages());
        assertEquals(3, beyond.totalPages());
        assertFalse(last.hasNext());
        assertFalse(beyond.hasNext());
        assertFalse(PageResult.of(page(2), 4, List.of(3, 4)).hasNext());
    }

    @Test
    void derivesPageCountWithoutOverflow() {
        final var first = PageResult.of(page(1), Long.MAX_VALUE, List.of(1, 2));
        assertEquals(Long.MAX_VALUE, first.total());
        assertEquals(4_611_686_018_427_387_904L, first.totalPages());
        assertTrue(first.hasNext());
        final var last = PageResult.of(page(first.totalPages()), Long.MAX_VALUE, List.of(1));
        assertFalse(last.hasNext());
        assertEquals(Long.MAX_VALUE, new PageResult<>(Long.MAX_VALUE, 1, Long.MAX_VALUE, List.of(1)).totalPages());
    }

    @Test
    void rejectsContradictionsAtBothEntryPoints() {
        reject(1, -1, List.of());
        reject(1, 2, null);
        reject(1, 2, Arrays.asList(1, null));
        reject(1, 3, List.of(1, 2, 3));
        reject(1, 2, List.of(1));
        reject(3, 5, List.of());
        reject(3, 5, List.of(1, 2));
        reject(4, 5, List.of(1));
        assertThrowsExactly(IllegalArgumentException.class, () -> PageResult.of(null, 0, List.of()));
    }

    private static void reject(final long no, final long total, final List<Integer> items) {
        assertThrowsExactly(IllegalArgumentException.class, () -> new PageResult<>(no, 2, total, items));
        assertThrowsExactly(IllegalArgumentException.class, () -> PageResult.of(page(no), total, items));
    }

    @Test
    void invalidResultMetadataIsNotAClientError() {
        assertThrowsExactly(IllegalArgumentException.class, () -> new PageResult<>(0, 2, 0, List.of()));
        assertThrowsExactly(IllegalArgumentException.class, () -> new PageResult<>(1, 0, 0, List.of()));
        assertThrowsExactly(IllegalArgumentException.class, () -> new PageResult<>(1, 101, 0, List.of()));
        assertThrowsExactly(IllegalArgumentException.class, () -> new PageResult<>(Long.MAX_VALUE, 2, 0, List.of()));
    }

    @Test
    void exposesOnlyFourJsonFieldsAndRoundTrips() throws Exception {
        final var json = new ObjectMapper();
        final var page = PageResult.of(page(2), 5, List.of(103, 102));
        final var encoded = json.writeValueAsBytes(page);
        assertEquals(json.readTree("""
                {"pageNo":2,"pageSize":2,"total":5,"items":[103,102]}
                """), json.readTree(encoded));
        assertEquals(page, json.readValue(encoded, new TypeReference<PageResult<Integer>>() {}));
    }

    @Test
    void mapsOnceInOrderAndIsolatesListStructure() {
        final var source = new ArrayList<>(List.of("a", "bb", "ccc"));
        final var result = new PageResult<>(2, 3, 8, source);
        source.clear();
        final var seen = new ArrayList<String>();
        final var mapped = result.map(value -> {
            seen.add(value);
            return value.length();
        });
        assertEquals(List.of("a", "bb", "ccc"), seen);
        assertEquals(seen, result.items());
        assertEquals(new PageResult<>(2, 3, 8, List.of(1, 2, 3)), mapped);
        assertThrows(UnsupportedOperationException.class, () -> result.items().clear());
        assertThrows(UnsupportedOperationException.class, () -> mapped.items().add(4));

        final var empty = PageResult.of(page(4), 5, List.of());
        assertEquals(empty, empty.map(value -> fail("空页不应执行转换")));
    }

    @Test
    void stopsImmediatelyOnExceptionOrNull() {
        final var page = new PageResult<>(1, 3, 3, List.of(1, 2, 3));
        final var failure = new IllegalStateException("第二行失败");
        final var calls = new AtomicInteger();
        final var actual = assertThrows(IllegalStateException.class, () -> page.map(value -> {
            if (calls.incrementAndGet() == 2) {
                throw failure;
            }
            return value;
        }));
        assertSame(failure, actual);
        assertEquals(2, calls.get());
        calls.set(0);
        assertThrowsExactly(IllegalArgumentException.class,
                () -> page.map(value -> calls.incrementAndGet() == 2 ? null : value));
        assertEquals(2, calls.get());
        assertEquals(List.of(1, 2, 3), page.items());
    }
}
