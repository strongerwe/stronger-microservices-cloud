package io.stronger.pagination;

import io.stronger.pagination.exception.InvalidPageRequestException;
import io.stronger.pagination.sort.Direction;
import io.stronger.pagination.sort.SortOrder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证分页边界、排序字段校验与固定数据集的翻页顺序
 *
 * <p>类型：class；源文件：PagePolicyTest.java</p>
 * <p>创建时间：2027/01/01 00:36</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class PagePolicyTest {

    private static final PagePolicy INITIAL = PagePolicy.byUniqueKey("id");
    private static final PagePolicy ORDERS = INITIAL.allowSort("createdAt", "amount")
            .defaultSort("createdAt", Direction.DESC);

    @Test
    void defaultsOnlyMissingValues() {
        final var request = new PageRequest<>(null, null, null, null, null);
        final var spec = INITIAL.resolve(request);
        assertEquals(1, spec.pageNo());
        assertEquals(10, spec.pageSize());
        assertEquals(0, spec.offset());
        assertEquals(List.of(new SortOrder("id", Direction.DESC)), spec.orders());
        assertNull(request.pageNo());
        assertNull(request.pageSize());
        assertNull(request.sortBy());
        assertNull(request.direction());

        final var max = INITIAL.resolve(new PageRequest<>(null, 100, null, null, null));
        assertEquals(1, max.pageNo());
        assertEquals(100, max.pageSize());
        assertEquals(0, max.offset());
        final var next = INITIAL.resolve(new PageRequest<>(2L, null, null, null, null));
        assertEquals(2, next.pageNo());
        assertEquals(10, next.pageSize());
        assertEquals(10, next.offset());
    }

    @ParameterizedTest
    @CsvSource({
            "0,10,,,pageNo", "-1,10,,,pageNo",
            "1,-1,,,pageSize", "1,0,,,pageSize", "1,101,,,pageSize",
            "9223372036854775807,2,,,pageNo",
            "1,10,createdAt,,direction", "1,10,,ASC,sortBy",
            "1,10,'',ASC,sortBy", "1,10,' ',DESC,sortBy",
            "1,10,id,'',direction", "1,10,id,asc,direction",
            "1,10,id,invalid,direction", "1,10,CreatedAt,DESC,sortBy",
            "1,10,unknown,ASC,sortBy", "1,10,'createdAt,id',DESC,sortBy",
            "1,10,amount + 1,DESC,sortBy"
    })
    void rejectsBeforeCountingOrReading(final long no, final int size, final String key,
                                        final String direction, final String field) {
        final var counts = new AtomicInteger();
        final var reads = new AtomicInteger();
        final var request = new PageRequest<>(no, size, key, direction, "private-query");
        final var error = assertThrows(InvalidPageRequestException.class, () -> {
            ORDERS.resolve(request);
            counts.incrementAndGet();
            reads.incrementAndGet();
        });
        assertEquals(field, error.field());
        assertFalse(error.getMessage().contains("private-query"));
        assertEquals(0, counts.get());
        assertEquals(0, reads.get());
    }

    @Test
    void usesLongOffsets() {
        assertEquals(3_000_000_000L,
                ORDERS.resolve(new PageRequest<>(30_000_001L, 100, null, null, null)).offset());
        assertEquals(Long.MAX_VALUE - 1,
                ORDERS.resolve(new PageRequest<>(Long.MAX_VALUE, 1, null, null, null)).offset());
    }

    @Test
    void separatesInvalidConfigurationFromInvalidRequests() {
        assertThrowsExactly(IllegalArgumentException.class, () -> PagePolicy.byUniqueKey(" "));
        assertThrowsExactly(IllegalArgumentException.class, () -> INITIAL.allowSort(""));
        assertThrowsExactly(IllegalArgumentException.class, () -> INITIAL.defaultSort("amount", Direction.ASC));
        assertThrowsExactly(IllegalArgumentException.class, () -> INITIAL.defaultSort("id", null));
        final var byAmount = new PageRequest<>(null, null, "amount", "DESC", null);
        assertThrows(InvalidPageRequestException.class, () -> INITIAL.resolve(byAmount));
        assertEquals(List.of(new SortOrder("amount", Direction.DESC), new SortOrder("id", Direction.DESC)),
                ORDERS.resolve(byAmount).orders());
    }

    @Test
    void breaksTiesBeforeTakingEachPage() {
        final var rows = new ArrayList<>(List.of(101, 102, 103, 104, 105));
        final var shuffle = new Random(42);
        for (int round = 0; round < 2; round++) {
            final var ids = new ArrayList<Integer>();
            for (long no = 1; no <= 3; no++) {
                Collections.shuffle(rows, shuffle);
                final var spec = ORDERS.resolve(new PageRequest<>(no, 2, null, null, null));
                assertEquals(List.of(new SortOrder("createdAt", Direction.DESC),
                        new SortOrder("id", Direction.DESC)), spec.orders());
                assertThrows(UnsupportedOperationException.class, () -> spec.orders().clear());
                ids.addAll(select(rows, spec));
            }
            assertEquals(List.of(105, 104, 103, 102, 101), ids);
        }
        final var asc = ORDERS.resolve(new PageRequest<>(1L, 2, "createdAt", "ASC", null));
        final var byId = ORDERS.resolve(new PageRequest<>(1L, 2, "id", "ASC", null));
        assertEquals(List.of(new SortOrder("createdAt", Direction.ASC), new SortOrder("id", Direction.ASC)),
                asc.orders());
        assertEquals(List.of(new SortOrder("id", Direction.ASC)), byId.orders());
        assertEquals(List.of(101, 102), select(rows, asc));
        assertEquals(List.of(101, 102), select(rows, byId));
    }

    private static List<Integer> select(final List<Integer> rows, final PageSpec spec) {
        Comparator<Integer> order = (left, right) -> 0;
        for (final var item : spec.orders()) {
            final Comparator<Integer> byKey = switch (item.key()) {
                case "createdAt" -> (left, right) -> 0; // 五笔订单的创建时间完全相同
                case "id" -> Integer::compare;
                default -> throw new IllegalArgumentException("未映射的字段");
            };
            order = order.thenComparing(item.direction() == Direction.ASC ? byKey : byKey.reversed());
        }
        return rows.stream().sorted(order).skip(spec.offset()).limit(spec.pageSize()).toList();
    }
}
