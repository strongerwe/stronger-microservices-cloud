package example.excel;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 模拟分页加载订单，并在写入单元格前一次解析当页的字典键
 *
 * <p>类型：class；源文件：OrderPages.java</p>
 * <p>创建时间：2026/12/31 16:06</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class OrderPages {

    private static final List<String> CHANNELS = List.of("01", "02", "99", "01");
    private final DictResolver resolver = new DictResolver(this::load);
    private final int failingPage;
    private int resolutions;
    private int queries;
    private boolean closed;

    OrderPages(final int failingPage) {
        this.failingPage = failingPage;
    }

    Stream<OrderRow> open() {
        return IntStream.range(0, 2).boxed().flatMap(this::page).onClose(() -> closed = true);
    }

    private Stream<OrderRow> page(final int page) {
        final var rows = new ArrayList<OrderRow>();
        final var keys = new ArrayList<DictKey>();
        for (int i = 0; i < CHANNELS.size(); i++) {
            final var row = new OrderRow();
            row.quantity = page * CHANNELS.size() + i + 1;
            row.orderNo = "00" + row.quantity;
            row.status = i % 2 == 0 ? "0" : "1";
            row.channel = CHANNELS.get(i);
            rows.add(row);
            keys.add(new DictKey("status", row.status));
            keys.add(new DictKey("channel", row.channel));
        }
        resolutions++;
        final var labels = resolver.resolve(keys);
        for (final var row : rows) {
            row.statusLabel = labels.get(new DictKey("status", row.status));
            row.channelLabel = labels.get(new DictKey("channel", row.channel));
        }
        return rows.stream();
    }

    private Map<DictKey, String> load(final Set<DictKey> keys) {
        queries++;
        if (queries == failingPage) {
            throw new IllegalStateException("渠道字典暂不可用");
        }
        // 一页 8 个字段去重为 5 个键。未知码 99 没有标签，两个门店共用同一名称。
        if (keys.size() != 5 || !keys.contains(new DictKey("channel", "99"))) {
            throw new IllegalStateException("字典键未按页收集");
        }
        return Map.of(new DictKey("status", "0"), "待支付", new DictKey("status", "1"), "已支付",
                new DictKey("channel", "01"), "门店", new DictKey("channel", "02"), "门店");
    }

    void verifyClosed() {
        if (!closed || resolutions != 2 || queries != 2) {
            throw new IllegalStateException("请核对游标状态及每页解析次数");
        }
        System.out.printf("按页解析=%d 业务查询=%d 游标已关闭%n", resolutions, queries);
    }
}
