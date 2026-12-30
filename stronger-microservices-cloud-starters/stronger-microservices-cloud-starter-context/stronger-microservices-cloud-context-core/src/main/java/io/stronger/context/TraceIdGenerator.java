package io.stronger.context;

import java.util.UUID;

/**
 * 生成同步调用的跟踪号
 *
 * <p>类型：interface；源文件：TraceIdGenerator.java</p>
 * <p>创建时间：2026/12/30 12:14</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@FunctionalInterface
public interface TraceIdGenerator {

    String generate();

    static String randomTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
