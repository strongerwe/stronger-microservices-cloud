package io.stronger.context;

import java.util.regex.Pattern;

/**
 * 保存单次同步调用的只读跟踪号
 *
 * <p>类型：record；源文件：StrongerContext.java</p>
 * <p>创建时间：2026/12/30 12:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public record StrongerContext(String traceId) {

    private static final Pattern TRACE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    public StrongerContext {
        if (!isValidTraceId(traceId)) {
            throw new IllegalArgumentException("traceId 必须为 1 至 64 位字母、数字、下划线或短横线");
        }
    }

    public static boolean isValidTraceId(final String value) {
        return value != null && TRACE_ID.matcher(value).matches();
    }
}
