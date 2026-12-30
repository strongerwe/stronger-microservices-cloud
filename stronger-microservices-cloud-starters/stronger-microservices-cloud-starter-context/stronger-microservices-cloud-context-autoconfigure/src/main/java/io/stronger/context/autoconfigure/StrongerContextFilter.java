package io.stronger.context.autoconfigure;

import io.stronger.context.StrongerContext;
import io.stronger.context.StrongerContextHolder;
import io.stronger.context.TraceIdGenerator;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.Enumeration;

/**
 * 为初始 Servlet 请求选择跟踪号并在同步调用期间绑定上下文
 *
 * <p>类型：class；源文件：StrongerContextFilter.java</p>
 * <p>创建时间：2026/12/30 12:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public class StrongerContextFilter implements Filter {

    private static final Logger LOG = LoggerFactory.getLogger(StrongerContextFilter.class);
    private final StrongerContextProperties properties;
    private final TraceIdGenerator generator;
    private final TraceIdResolver resolver;

    public StrongerContextFilter(final StrongerContextProperties properties, final TraceIdGenerator generator,
                                 final TraceIdResolver resolver) {
        this.properties = properties;
        this.generator = generator;
        this.resolver = resolver;
    }

    @Override
    public void doFilter(final ServletRequest request, final ServletResponse response, final FilterChain chain)
            throws IOException, ServletException {
        if (request.getDispatcherType() != DispatcherType.REQUEST || !(request instanceof HttpServletRequest httpRequest)
                || !(response instanceof HttpServletResponse httpResponse)) {
            chain.doFilter(request, response);
            return;
        }

        final StrongerContext context = new StrongerContext(selectTraceId(httpRequest));
        writeHeader(httpResponse, context.traceId());
        try {
            StrongerContextHolder.callWith(context, () -> {
                chain.doFilter(request, response);
                return null;
            });
        } catch (final IOException | ServletException | RuntimeException failure) {
            throw failure;
        } catch (final Exception unexpected) {
            // ScopedValue 回调以一个异常类型表示 FilterChain 声明的两种受检异常。
            throw new ServletException(unexpected);
        }
    }

    private String selectTraceId(final HttpServletRequest request) {
        try {
            final String host = MDC.get("traceId");
            if (StrongerContext.isValidTraceId(host)) {
                return host;
            }
        } catch (final RuntimeException failure) {
            LOG.warn("读取宿主跟踪号失败 {}", failure.getClass().getName());
        }
        if (properties.acceptIncomingTraceId()) {
            final String incoming = resolveHeader(request);
            if (StrongerContext.isValidTraceId(incoming)) {
                return incoming;
            }
        }
        try {
            final String generated = generator.generate();
            if (StrongerContext.isValidTraceId(generated)) {
                return generated;
            }
        } catch (final RuntimeException failure) {
            LOG.warn("自定义跟踪号生成失败 {}", failure.getClass().getName());
        }
        return TraceIdGenerator.randomTraceId();
    }

    private String resolveHeader(final HttpServletRequest request) {
        try {
            final Enumeration<String> values = request.getHeaders(properties.traceIdHeader());
            if (values == null || !values.hasMoreElements()) {
                return null;
            }
            final String candidate = values.nextElement();
            if (!values.hasMoreElements() && StrongerContext.isValidTraceId(candidate)) {
                return resolver.resolve(candidate);
            }
        } catch (final RuntimeException failure) {
            LOG.warn("解析上游跟踪号失败 {}", failure.getClass().getName());
        }
        return null;
    }

    private void writeHeader(final HttpServletResponse response, final String traceId) {
        if (!properties.writeResponseHeader()) {
            return;
        }
        try {
            final String name = properties.traceIdHeader();
            if (!response.isCommitted() && !response.containsHeader(name)) {
                response.setHeader(name, traceId);
            }
        } catch (final RuntimeException failure) {
            LOG.warn("写入响应跟踪号失败 {}", failure.getClass().getName());
        }
    }
}
