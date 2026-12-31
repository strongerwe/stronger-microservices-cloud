package io.stronger.dict.web;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictResolver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 收集单次响应的写入位置并在整批加载成功后按原顺序填充
 *
 * <p>类型：class；源文件：DictBatch.java</p>
 * <p>创建时间：2026/12/30 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
final class DictBatch {

    private final Set<DictKey> keys = new HashSet<>();
    private final List<Slot> slots = new ArrayList<>();

    void add(final DictKey key, final Consumer<String> writer) {
        if (key.code() != null && !key.code().isBlank()) {
            keys.add(key);
        }
        slots.add(new Slot(key, writer));
    }

    void apply(final DictResolver resolver) {
        final Map<DictKey, String> labels = keys.isEmpty() ? Map.of() : resolver.resolve(keys);
        for (final var slot : slots) {
            slot.writer().accept(labels.get(slot.key()));
        }
    }

    /**
     * 关联原始字典键与当前响应的标签写入位置
     *
     * <p>类型：record；源文件：DictBatch.java</p>
     * <p>创建时间：2026/12/30 20:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private record Slot(DictKey key, Consumer<String> writer) {
    }
}
