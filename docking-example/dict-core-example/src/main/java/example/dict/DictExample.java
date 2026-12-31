package example.dict;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictLoadException;
import io.stronger.dict.DictResolver;
import io.stronger.dict.EnumDictProvider;
import io.stronger.dict.RoutingDictProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * 比较同一页订单使用业务字典、枚举字典和混合路由时的读取次数
 *
 * <p>类型：class；源文件：DictExample.java</p>
 * <p>创建时间：2026/12/30 19:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class DictExample {

    private static final String STATUS = "sys.order_status";
    private static final List<String> CODES = List.of("0", "01", "1");

    private DictExample() {
    }

    public static void main(final String[] args) {
        final var system = EnumDictProvider.builder()
                .register(STATUS, OrderStatus.class)
                .build();
        final var business = new BusinessDictProvider();
        final var mixed = new DictResolver(new RoutingDictProvider(system, business));

        final var businessPage = new ArrayList<DictKey>();
        final var systemPage = new ArrayList<DictKey>();
        final var mixedPage = new ArrayList<DictKey>();
        for (int i = 0; i < 100; i++) {
            final var code = CODES.get(i % CODES.size());
            final var status = new DictKey(STATUS, code);
            final var channel = new DictKey("channel", i % 2 == 0 ? "01" : "02");
            businessPage.add(new DictKey("order_status", code));
            businessPage.add(channel);
            systemPage.add(status);
            mixedPage.add(status);
            mixedPage.add(channel);
        }

        show("纯业务", new DictResolver(business), businessPage, business);
        show("纯系统", new DictResolver(system), systemPage, business);
        show("混合", mixed, mixedPage, business);

        final var unknown = new DictKey(STATUS, "99");
        final var labels = mixed.resolve(List.of(unknown));
        System.out.println("未知状态 code=" + unknown.code() + " label=" + labels.get(unknown));
        try {
            mixed.resolve(List.of(new DictKey("channel", "01"), new DictKey("sys.missing", "01")));
        } catch (final DictLoadException failure) {
            System.out.println("漏注册 " + failure.getMessage() + "，业务累计调用=" + business.calls());
        }
    }

    private static void show(final String title, final DictResolver resolver, final List<DictKey> keys,
                             final BusinessDictProvider business) {
        final int calls = business.calls();
        final int reads = business.reads();
        final var labels = resolver.resolve(keys);
        final var displayed = keys.stream().map(labels::get).toList();
        System.out.printf("%s 字段=%d 命中键=%d 业务调用=%d 模拟读取=%d 前两项=%s%n",
                title, displayed.size(), labels.size(), business.calls() - calls, business.reads() - reads,
                displayed.subList(0, 2));
    }
}
