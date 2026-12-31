package io.stronger.dict;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 校验并去重一批字典键，返回本次查询的不可变命中快照
 *
 * <p>类型：class；源文件：DictResolver.java</p>
 * <p>创建时间：2026/12/30 19:07</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class DictResolver {

    private final DictProvider provider;

    public DictResolver(final DictProvider provider) {
        this.provider = Objects.requireNonNull(provider, "字典提供方不能为空");
    }

    /**
     * 仅提交有编码的键。调用方可按原行顺序读取标签，未知编码不在结果中。
     *
     * @throws IllegalArgumentException 集合或键为空引用，或者字典类型为空时抛出
     * @throws DictLoadException        提供方加载失败或返回非法结果时抛出
     */
    public Map<DictKey, String> resolve(final Collection<DictKey> keys) {
        if (keys == null) {
            throw new IllegalArgumentException("字典键集合不能为空");
        }
        final var distinct = new HashSet<DictKey>();
        for (final var key : keys) {
            if (key == null || key.type() == null || key.type().isBlank()) {
                throw new IllegalArgumentException("字典键和类型不能为空");
            }
            if (key.code() != null && !key.code().isBlank()) {
                distinct.add(key);
            }
        }
        return loadBatch(provider, distinct);
    }

    // 路由委托业务提供方时也按其实际收到的子集校验，防止越界返回系统标签。
    static Map<DictKey, String> loadBatch(final DictProvider provider, final Set<DictKey> keys) {
        if (keys.isEmpty()) {
            return Map.of();
        }
        try {
            final var labels = provider.load(Collections.unmodifiableSet(keys));
            if (labels == null) {
                throw new DictLoadException("字典提供方未返回结果");
            }
            // 只校验将要返回的这份快照，避免数据源刷新改变已经校验的结果。
            final var snapshot = Map.copyOf(labels);
            snapshot.forEach((key, label) -> {
                if (!keys.contains(key)) {
                    throw new DictLoadException("字典提供方返回了未请求的键");
                }
                if (label.isBlank()) {
                    throw new DictLoadException("字典标签不能为空");
                }
            });
            return snapshot;
        } catch (final DictLoadException failure) {
            throw failure;
        } catch (final RuntimeException cause) {
            throw new DictLoadException("批量加载字典失败", cause);
        }
    }
}
