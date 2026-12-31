package io.stronger.dict;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证整页查询计数、按原行组装和重复序列化行为
 *
 * <p>类型：class；源文件：DictPageTest.java</p>
 * <p>创建时间：2026/12/30 19:08</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class DictPageTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> CODES = List.of("0", "01", "1");
    private static final List<String> LABELS = List.of("待支付", "已支付", "已取消");

    @Test
    void resolvesAllBusinessFieldsInOneCall() throws Exception {
        assertPage("order_status", 2);
    }

    @Test
    void sendsOnlyTwoChannelsForMixedPage() throws Exception {
        assertPage("sys.order_status", 1);
    }

    private static void assertPage(final String statusType, final int expectedReads) throws Exception {
        final var business = new CountingBusiness();
        final DictProvider provider = statusType.equals("order_status") ? business : new RoutingDictProvider(
                EnumDictProvider.builder().register(statusType, OrderStatus.class).build(), business);
        final var keys = new ArrayList<DictKey>();
        for (int i = 0; i < 100; i++) {
            keys.add(new DictKey(statusType, CODES.get(i % 3)));
            keys.add(new DictKey("channel", i % 2 == 0 ? "01" : "02"));
        }
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(batch -> {
            calls.incrementAndGet();
            assertEquals(5, batch.size());
            assertThrows(UnsupportedOperationException.class, batch::clear);
            return provider.load(batch);
        });
        final var labels = resolver.resolve(keys);
        assertEquals(5, labels.size());
        if (expectedReads == 1) {
            assertEquals(Set.of(new DictKey("channel", "01"), new DictKey("channel", "02")), business.received);
        } else {
            assertEquals(Set.copyOf(keys), business.received);
        }
        assertEquals(1, calls.get());
        assertEquals(1, business.calls);
        assertEquals(expectedReads, business.reads);

        final var rows = new ArrayList<OrderView>();
        for (int i = 0; i < keys.size(); i += 2) {
            final var status = keys.get(i);
            final var channel = keys.get(i + 1);
            rows.add(new OrderView(status.code(), labels.get(status), channel.code(), labels.get(channel)));
        }
        for (int output = 0; output < 2; output++) {
            final var page = JSON.readTree(JSON.writeValueAsBytes(rows));
            assertEquals(100, page.size());
            for (int i = 0; i < page.size(); i++) {
                final var row = page.get(i);
                assertEquals(CODES.get(i % 3), row.get("statusCode").asText());
                assertEquals(LABELS.get(i % 3), row.get("statusLabel").asText());
                assertEquals(i % 2 == 0 ? "01" : "02", row.get("channelCode").asText());
                assertEquals(i % 2 == 0 ? "小程序" : "门店", row.get("channelLabel").asText());
            }
        }
        assertEquals(1, calls.get());
        assertEquals(1, business.calls);
        assertEquals(expectedReads, business.reads);
    }

    @Test
    void preservesDelimitersAndMissingLabelsOnRepeatedSerialization() throws Exception {
        final var first = new DictKey("a:b", "c");
        final var second = new DictKey("a", "b:c");
        final var unknown = new DictKey("a", "99");
        final var calls = new AtomicInteger();
        final var resolver = new DictResolver(keys -> {
            calls.incrementAndGet();
            return Map.of(first, "甲", second, "乙");
        });
        final var keys = List.of(first, second, unknown, first);
        final var labels = resolver.resolve(keys);
        final var rows = keys.stream()
                .map(key -> new OrderView(key.code(), labels.get(key), null, null)).toList();
        for (int output = 0; output < 2; output++) {
            final var page = JSON.readTree(JSON.writeValueAsBytes(rows));
            assertEquals("甲", page.get(0).get("statusLabel").asText());
            assertEquals("b:c", page.get(1).get("statusCode").asText());
            assertEquals("乙", page.get(1).get("statusLabel").asText());
            assertEquals("99", page.get(2).get("statusCode").asText());
            assertTrue(page.get(2).get("statusLabel").isNull());
            assertEquals(page.get(0), page.get(3));
        }
        assertEquals(1, calls.get());
    }

    @Test
    void retainsBlankAndUnknownValuesWithNullLabels() throws Exception {
        final var keys = List.of(new DictKey("channel", null), new DictKey("channel", " "),
                new DictKey("channel", "99"));
        final var labels = new DictResolver(new CountingBusiness()).resolve(keys);
        final var rows = keys.stream()
                .map(key -> new OrderView(null, null, key.code(), labels.get(key))).toList();
        final var output = JSON.readTree(JSON.writeValueAsBytes(rows));
        assertTrue(output.get(0).get("channelCode").isNull());
        assertEquals(" ", output.get(1).get("channelCode").asText());
        assertEquals("99", output.get(2).get("channelCode").asText());
        output.forEach(row -> assertTrue(row.get("channelLabel").isNull()));
    }

    /**
     * 保留订单状态和渠道原码及标签的测试视图
     *
     * <p>类型：record；源文件：DictPageTest.java</p>
     * <p>创建时间：2026/12/30 19:08</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private record OrderView(String statusCode, String statusLabel, String channelCode, String channelLabel) {
    }

    /**
     * 按类型模拟分组读取并分别统计提供方调用和底层读取
     *
     * <p>类型：class；源文件：DictPageTest.java</p>
     * <p>创建时间：2026/12/30 19:08</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private static final class CountingBusiness implements DictProvider {

        private int calls;
        private int reads;
        private Set<DictKey> received;

        @Override
        public Map<DictKey, String> load(final Set<DictKey> keys) {
            calls++;
            received = keys;
            assertThrows(UnsupportedOperationException.class, keys::clear);
            final var result = new HashMap<DictKey, String>();
            for (final var type : keys.stream().map(DictKey::type).distinct().toList()) {
                reads++;
                final var values = switch (type) {
                    case "order_status" -> Map.of("0", "待支付", "01", "已支付", "1", "已取消");
                    case "channel" -> Map.of("01", "小程序", "02", "门店");
                    default -> throw new AssertionError("意外的业务字典类型 " + type);
                };
                values.forEach((code, label) -> {
                    final var key = new DictKey(type, code);
                    if (keys.contains(key)) {
                        result.put(key, label);
                    }
                });
            }
            return result;
        }
    }
}
