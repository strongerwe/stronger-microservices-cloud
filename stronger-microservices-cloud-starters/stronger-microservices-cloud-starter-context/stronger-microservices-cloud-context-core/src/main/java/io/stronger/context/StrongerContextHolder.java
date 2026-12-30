package io.stronger.context;

import org.slf4j.MDC;

import java.util.Objects;

/**
 * 绑定同步回调的请求上下文并提供只读查询
 *
 * <p>类型：class；源文件：StrongerContextHolder.java</p>
 * <p>创建时间：2026/12/30 12:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class StrongerContextHolder {

    private static final ScopedValue<StrongerContext> CURRENT = ScopedValue.newInstance();

    private StrongerContextHolder() {
    }

    /**
     * 未进入作用域时返回 null，不读取宿主 MDC。
     */
    public static String getTraceId() {
        return CURRENT.isBound() ? CURRENT.get().traceId() : null;
    }

    /**
     * 仅在 action 执行期间绑定上下文，退出时恢复外层标识并原样传递异常。
     */
    public static <R, X extends Throwable> R callWith(final StrongerContext context,
                                                      final ScopedValue.CallableOp<R, X> action) throws X {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(action, "action");
        return ScopedValue.where(CURRENT, context).call(() -> {
            try (final var ignored = TraceIdBinding.open(MDC.getMDCAdapter(), context.traceId())) {
                return action.call();
            }
        });
    }
}
