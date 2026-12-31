package io.stronger.dict;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证批量加载的输入边界、快照、故障传播和并发隔离
 *
 * <p>类型：class；源文件：DictResolverTest.java</p>
 * <p>创建时间：2026/12/30 19:08</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class DictResolverTest {

    private static final DictKey PENDING = new DictKey("order_status", "0");
    private static final DictKey UNKNOWN = new DictKey("order_status", "99");
    private static final DictKey CHANNEL = new DictKey("channel", "01");

    @Test
    void keepsExactKeysAndEqualLabelsWithoutChangingInput() {
        final var input = new ArrayList<>(List.of(
                new DictKey("order_status", "01"), new DictKey("order_status", "1"), CHANNEL,
                new DictKey("a:b", "c"), new DictKey("a", "b:c"),
                new DictKey("A", "b:c"), new DictKey("a", " b:c "), CHANNEL));
        final var original = List.copyOf(input);
        final var expected = Set.copyOf(input);
        final DictProvider provider = keys -> {
            assertEquals(7, keys.size());
            assertEquals(expected, keys);
            assertThrows(UnsupportedOperationException.class, keys::clear);
            final var labels = new HashMap<DictKey, String>();
            keys.forEach(key -> labels.put(key, "已完成"));
            return labels;
        };

        final var result = new DictResolver(provider).resolve(input);

        assertEquals(original, input);
        assertEquals(expected, result.keySet());
        original.forEach(key -> assertEquals("已完成", result.get(key)));
    }

    @Test
    void skipsMissingCodesAndDistinguishesSuccessfulMisses() {
        final var requests = new ArrayList<Set<DictKey>>();
        final var resolver = new DictResolver(keys -> {
            requests.add(keys);
            return keys.contains(PENDING) ? Map.of(PENDING, "待支付") : Map.of();
        });
        final var blanks = List.of(new DictKey("channel", null),
                new DictKey("channel", ""), new DictKey("channel", " \t"));

        for (final var batch : List.of(List.<DictKey>of(), blanks)) {
            final var empty = resolver.resolve(batch);
            assertTrue(empty.isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> empty.put(PENDING, "改写"));
        }
        assertTrue(requests.isEmpty());

        final var mixed = new ArrayList<>(blanks);
        mixed.addAll(List.of(PENDING, PENDING, UNKNOWN));
        assertEquals(Map.of(PENDING, "待支付"), resolver.resolve(mixed));
        assertEquals(Map.of(), resolver.resolve(List.of(UNKNOWN)));
        assertEquals(List.of(Set.of(PENDING, UNKNOWN), Set.of(UNKNOWN)), requests);
    }

    @Test
    void rejectsNullCollectionAndNullKeyBeforeLoading() {
        final var resolver = new DictResolver(keys -> fail("非法请求不应查询"));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(null));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(Arrays.asList(PENDING, null)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "\t"})
    void validatesTypeBeforeSkippingCode(final String type) {
        final var resolver = new DictResolver(keys -> fail("非法类型不应查询"));
        for (final var code : Arrays.asList(null, "01")) {
            assertThrows(IllegalArgumentException.class,
                    () -> resolver.resolve(List.of(PENDING, new DictKey(type, code))));
        }
    }

    @Test
    void rejectsNullResultsNullKeysAndExtraKeys() {
        assertFailedOnce(keys -> null);
        assertFailedOnce(keys -> Collections.singletonMap(null, "空键"));
        assertFailedOnce(keys -> Map.of(PENDING, "待支付", UNKNOWN, "额外键"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsInvalidLabels(final String label) {
        assertFailedOnce(keys -> Collections.singletonMap(PENDING, label));
    }

    @Test
    void preservesFailureAndNeverRetriesOrExposesTheFirstGroup() {
        final var cause = new TimeoutException("第二组超时");
        final var timeout = new DictLoadException("未完成", cause);
        assertSame(cause, assertFailedOnce(keys -> {
            throw timeout;
        }).getCause());
        for (final var reason : List.of("分组不完整", "同键标签冲突")) {
            final var failure = new IllegalStateException(reason);
            assertSame(failure, assertFailedOnce(keys -> {
                throw failure;
            }).getCause());
        }
    }

    private static DictLoadException assertFailedOnce(final DictProvider provider) {
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(keys -> {
            calls.incrementAndGet();
            return provider.load(keys);
        });
        final var error = assertThrows(DictLoadException.class,
                () -> resolver.resolve(List.of(PENDING, CHANNEL)));
        assertEquals(1, calls.get());
        return error;
    }

    @Test
    void refreshesEachBatchAndDetachesAllSnapshotsIncludingDeletion() {
        final var source = new HashMap<DictKey, String>();
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(keys -> {
            calls.incrementAndGet();
            return source;
        });

        source.put(CHANNEL, "小程序");
        final var first = resolver.resolve(List.of(CHANNEL));
        source.put(CHANNEL, "线上");
        final var second = resolver.resolve(List.of(CHANNEL));
        source.remove(CHANNEL);
        final var last = resolver.resolve(List.of(CHANNEL));

        assertEquals(Map.of(CHANNEL, "小程序"), first);
        assertEquals(Map.of(CHANNEL, "线上"), second);
        assertTrue(last.isEmpty());
        assertEquals(3, calls.get());
        for (final var snapshot : List.of(first, second, last)) {
            assertThrows(UnsupportedOperationException.class, () -> snapshot.put(CHANNEL, "新值"));
        }
    }

    @Test
    void isolatesOverlappingLanguageScopes() throws Exception {
        final var barrier = new CyclicBarrier(2);
        final var paid = new DictKey("order_status", "01");
        final var zhCalls = new AtomicInteger();
        final var enCalls = new AtomicInteger();
        final var zh = new DictResolver(keys -> {
            zhCalls.incrementAndGet();
            awaitBoth(barrier);
            return Map.of(paid, "已支付");
        });
        final var en = new DictResolver(keys -> {
            enCalls.incrementAndGet();
            awaitBoth(barrier);
            return Map.of(paid, "Paid");
        });
        try (final var pool = Executors.newFixedThreadPool(2)) {
            final var first = pool.submit(() -> zh.resolve(List.of(paid)));
            final var second = pool.submit(() -> en.resolve(List.of(paid)));
            assertEquals(Map.of(paid, "已支付"), first.get(5, TimeUnit.SECONDS));
            assertEquals(Map.of(paid, "Paid"), second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(1, zhCalls.get());
        assertEquals(1, enCalls.get());
    }

    private static void awaitBoth(final CyclicBarrier barrier) {
        try {
            barrier.await(3, TimeUnit.SECONDS);
        } catch (final Exception failure) {
            throw new AssertionError(failure);
        }
    }
}
