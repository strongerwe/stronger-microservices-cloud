package io.stronger.feign;

import feign.RequestTemplate;
import io.stronger.context.StrongerContext;
import io.stronger.context.StrongerContextHolder;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核对出站跟踪头的来源、替换与隔离
 *
 * <p>类型：class；源文件：StrongerTraceInterceptorTest.java</p>
 * <p>创建时间：2026/12/30 14:56</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class StrongerTraceInterceptorTest {
    @Test
    void usesOnlyBoundValuesAndOnlyOneConfiguredHeader() {
        final var trace = new StrongerTraceInterceptor("X-Request-Id");
        final var template = new RequestTemplate().header("Other", "keep");
        try (final var ignored = MDC.putCloseable("traceId", "host")) {
            trace.apply(template);
            assertFalse(template.headers().containsKey("X-Request-Id"));
            template.header("x-request-id", "one", "two");
            final var original = template.headers();
            trace.apply(template);
            assertEquals(original, template.headers());
            StrongerContextHolder.callWith(new StrongerContext("order-42"), () -> {
                trace.apply(template);
                trace.apply(template);
                return null;
            });
            assertEquals("host", MDC.get("traceId"));
        }
        assertEquals(List.of("order-42"), List.copyOf(template.headers().get("X-Request-Id")));
        assertEquals(List.of("keep"), List.copyOf(template.headers().get("Other")));
        assertEquals(2, template.headers().size());
    }
}
