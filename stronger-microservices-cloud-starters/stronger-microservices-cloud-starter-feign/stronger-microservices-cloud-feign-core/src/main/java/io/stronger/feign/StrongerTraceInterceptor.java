package io.stronger.feign;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import io.stronger.context.StrongerContextHolder;

import java.util.Objects;

/**
 * 将当前作用域的单个跟踪号写入选定客户端的请求模板
 *
 * <p>类型：class；源文件：StrongerTraceInterceptor.java</p>
 * <p>创建时间：2026/12/30 14:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class StrongerTraceInterceptor implements RequestInterceptor {
    private final String header;

    public StrongerTraceInterceptor(final String header) {
        this.header = Objects.requireNonNull(header);
    }

    @Override
    public void apply(final RequestTemplate template) {
        final String traceId = StrongerContextHolder.getTraceId();
        if (traceId != null) {
            template.removeHeader(header);
            template.header(header, traceId);
        }
    }
}
