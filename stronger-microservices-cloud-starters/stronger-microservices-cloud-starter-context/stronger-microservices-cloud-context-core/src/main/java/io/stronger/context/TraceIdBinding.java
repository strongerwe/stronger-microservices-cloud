package io.stronger.context;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.MDCAdapter;

import java.util.Map;

/**
 * 逐层保存与恢复 MDC 中的 traceId，保留下游对其他键的修改
 *
 * <p>类型：record；源文件：TraceIdBinding.java</p>
 * <p>创建时间：2026/12/30 12:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
record TraceIdBinding(MDCAdapter adapter, String previous, boolean present) implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(TraceIdBinding.class);
    private static final String KEY = "traceId";

    static TraceIdBinding open(final MDCAdapter adapter, final String traceId) {
        final TraceIdBinding binding;
        try {
            final String previous = adapter.get(KEY);
            // 仅当 get 无法区分键缺失与显式 null 时检查键是否存在。
            final Map<String, String> values = previous == null ? adapter.getCopyOfContextMap() : null;
            binding = new TraceIdBinding(adapter, previous, previous != null || values != null && values.containsKey(KEY));
        } catch (final RuntimeException failure) {
            LOG.warn("读取 MDC 跟踪号失败 {}", failure.getClass().getName());
            return null;
        }
        try {
            adapter.put(KEY, traceId);
        } catch (final RuntimeException failure) {
            // 后端可能已经写入，退出时仍尝试恢复。
            LOG.warn("写入 MDC 跟踪号失败 {}", failure.getClass().getName());
        }
        return binding;
    }

    @Override
    public void close() {
        try {
            if (present) {
                adapter.put(KEY, previous);
            } else {
                adapter.remove(KEY);
            }
        } catch (final RuntimeException failure) {
            LOG.warn("恢复 MDC 跟踪号失败 {}", failure.getClass().getName());
        }
    }
}
