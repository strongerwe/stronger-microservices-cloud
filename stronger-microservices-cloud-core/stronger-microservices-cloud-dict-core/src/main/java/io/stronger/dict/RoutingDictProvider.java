package io.stronger.dict;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 将系统字典与业务字典按类型分流，在合并前校验业务子集
 *
 * <p>类型：class；源文件：RoutingDictProvider.java</p>
 * <p>创建时间：2026/12/30 19:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class RoutingDictProvider implements DictProvider {

    private final EnumDictProvider system;
    private final DictProvider business;

    public RoutingDictProvider(final EnumDictProvider system, final DictProvider business) {
        this.system = Objects.requireNonNull(system, "系统字典提供方不能为空");
        this.business = Objects.requireNonNull(business, "业务字典提供方不能为空");
    }

    @Override
    public Map<DictKey, String> load(final Set<DictKey> keys) {
        final var systemKeys = new HashSet<DictKey>();
        final var businessKeys = new HashSet<DictKey>();
        for (final var key : keys) {
            if (EnumDictProvider.isSystemType(key.type())) {
                systemKeys.add(key);
            } else {
                businessKeys.add(key);
            }
        }

        // 先查本地，类型漏注册时在业务访问前终止。未知系统编码也不回源。
        if (systemKeys.isEmpty()) {
            return DictResolver.loadBatch(business, businessKeys);
        }
        final var local = system.load(systemKeys);
        if (businessKeys.isEmpty()) {
            return local;
        }
        final var labels = new HashMap<>(local);
        labels.putAll(DictResolver.loadBatch(business, businessKeys));
        return labels;
    }
}
