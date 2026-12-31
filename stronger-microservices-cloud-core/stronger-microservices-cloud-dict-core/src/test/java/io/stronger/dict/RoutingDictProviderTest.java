package io.stronger.dict;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证系统字典不回源、混合查询的子集隔离与整批失败
 *
 * <p>类型：class；源文件：RoutingDictProviderTest.java</p>
 * <p>创建时间：2026/12/30 19:10</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class RoutingDictProviderTest {

    private static final DictKey PAID = new DictKey("sys.order_status", "01");
    private static final DictKey UNKNOWN = new DictKey("sys.order_status", "99");
    private static final DictKey CHANNEL = new DictKey("channel", "01");
    private final EnumDictProvider system = EnumDictProvider.builder()
            .register("sys.order_status", OrderStatus.class).build();

    @Test
    void doesNotFallBackForUnknownCodesEvenWhenBusinessHasTheSameKey() {
        final var requests = new ArrayList<Set<DictKey>>();
        final var resolver = new DictResolver(new RoutingDictProvider(system, keys -> {
            requests.add(keys);
            if (keys.contains(UNKNOWN)) {
                return Map.of(UNKNOWN, "错误来源");
            }
            return Map.of(CHANNEL, "小程序");
        }));

        assertTrue(resolver.resolve(List.of(UNKNOWN)).isEmpty());
        assertTrue(requests.isEmpty());
        final var labels = resolver.resolve(List.of(CHANNEL, UNKNOWN, CHANNEL));
        assertEquals(Map.of(CHANNEL, "小程序"), labels);
        assertNull(labels.get(UNKNOWN));
        assertEquals("99", UNKNOWN.code());
        assertEquals(List.of(Set.of(CHANNEL)), requests);
    }

    @Test
    void stopsBeforeBusinessWhenAnySystemTypeIsUnregistered() {
        final var resolver = new DictResolver(new RoutingDictProvider(system,
                keys -> fail("配置缺失时不应访问业务源")));
        final var missing = new DictKey("sys.missing", "01");
        assertThrows(DictLoadException.class, () -> resolver.resolve(List.of(CHANNEL, PAID, missing)));
    }

    @Test
    void batchesBusinessOnlyKeysAndMatchesThePrefixExactly() {
        final var source = Map.of(CHANNEL, "小程序",
                new DictKey("Sys.status", "01"), "其他", new DictKey("system.status", "01"), "其他");
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(new RoutingDictProvider(system, keys -> {
            calls.incrementAndGet();
            assertEquals(source.keySet(), keys);
            assertThrows(UnsupportedOperationException.class, keys::clear);
            return source;
        }));
        assertEquals(source, resolver.resolve(source.keySet()));
        assertEquals(1, calls.get());
    }

    @Test
    void rejectsBusinessResultsOutsideTheirOwnSubsetIncludingRequestedSystemKeys() {
        assertMixedFailure(keys -> Map.of(CHANNEL, "小程序", PAID, "覆盖"));
        assertMixedFailure(keys -> Map.of(UNKNOWN, "填补缺失项"));
        assertMixedFailure(keys -> Map.of(CHANNEL, " "));
        assertMixedFailure(keys -> null);
    }

    @Test
    void keepsBusinessFailureAndDiscardsLocalHits() {
        final var timeout = new IllegalStateException("业务查询超时");
        final var error = assertMixedFailure(keys -> {
            throw timeout;
        });
        assertSame(timeout, error.getCause());
    }

    private DictLoadException assertMixedFailure(final DictProvider provider) {
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(new RoutingDictProvider(system, keys -> {
            calls.incrementAndGet();
            assertEquals(Set.of(CHANNEL), keys);
            return provider.load(keys);
        }));
        final var failure = assertThrows(DictLoadException.class,
                () -> resolver.resolve(List.of(PAID, UNKNOWN, CHANNEL)));
        assertEquals(1, calls.get());
        return failure;
    }
}
