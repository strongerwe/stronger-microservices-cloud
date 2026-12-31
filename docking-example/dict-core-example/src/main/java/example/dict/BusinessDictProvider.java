package example.dict;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用内存数据模拟业务字典的分组读取，统计调用与读取次数
 *
 * <p>类型：class；源文件：BusinessDictProvider.java</p>
 * <p>创建时间：2026/12/30 19:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
final class BusinessDictProvider implements DictProvider {

    private final Map<String, Map<String, String>> source = Map.of(
            "order_status", Map.of("0", "待支付", "01", "已支付", "1", "已取消"),
            "channel", Map.of("01", "小程序", "02", "门店"));
    private int calls;
    private int reads;

    @Override
    public Map<DictKey, String> load(final Set<DictKey> keys) {
        calls++;
        final var labels = new HashMap<DictKey, String>();
        final var groups = keys.stream().collect(Collectors.groupingBy(DictKey::type));
        for (final var group : groups.entrySet()) {
            // 实际接入时可在此按类型批量查询。查询失败应抛出异常。
            reads++;
            final var values = source.getOrDefault(group.getKey(), Map.of());
            for (final var key : group.getValue()) {
                final var label = values.get(key.code());
                if (label != null) {
                    labels.put(key, label);
                }
            }
        }
        return labels;
    }

    int calls() {
        return calls;
    }

    int reads() {
        return reads;
    }
}
