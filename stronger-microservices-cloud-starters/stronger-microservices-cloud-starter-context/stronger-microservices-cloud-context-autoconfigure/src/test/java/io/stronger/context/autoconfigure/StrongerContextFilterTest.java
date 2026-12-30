package io.stronger.context.autoconfigure;

import io.stronger.context.StrongerContextHolder;
import io.stronger.context.TraceIdGenerator;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证跟踪号选择、故障降级和请求委派边界
 *
 * <p>类型：class；源文件：StrongerContextFilterTest.java</p>
 * <p>创建时间：2026/12/30 12:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class StrongerContextFilterTest {

    private static final String HEADER = "X-Request-Id";
    private static final StrongerContextProperties TRUSTED = new StrongerContextProperties(true, HEADER, true, true);
    private final AtomicInteger generations = new AtomicInteger();
    private final AtomicInteger resolutions = new AtomicInteger();
    private final StrongerContextFilter filter = new StrongerContextFilter(TRUSTED, this::generate, candidate -> {
        resolutions.incrementAndGet();
        return candidate;
    });

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    private String generate() {
        return "local-" + generations.incrementAndGet();
    }

    @Test
    void ignoresHeadersWithoutTrustAndSkipsReadingWhenHostWins() throws Exception {
        final var request = new MockHttpServletRequest() {
            @Override
            public Enumeration<String> getHeaders(final String name) {
                throw new AssertionError("不应访问上游头");
            }
        };
        final var properties = new StrongerContextProperties(true, HEADER, false, false);
        final var local = new StrongerContextFilter(properties, this::generate, value -> fail());
        final var response = new MockHttpServletResponse();
        local.doFilter(request, response, (req, res) -> assertCurrent("local-1"));
        assertFalse(response.containsHeader(HEADER));
        MDC.put("traceId", "host-7");
        filter.doFilter(request, response, (req, res) -> assertCurrent("host-7"));
        assertEquals("host-7", MDC.get("traceId"));
        assertEquals(1, generations.get());
        assertEquals(0, resolutions.get());
    }

    @Test
    void acceptsOnlyOneValidValueAndRestoresHostState() throws Exception {
        MDC.put("tag", "keep");
        MDC.put("traceId", "invalid old");
        for (final String value : List.of("a", "A_-9".repeat(16))) {
            final var request = incoming(value);
            final var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> {
                assertCurrent(value);
                assertThat(response.getHeaders(HEADER)).containsExactly(value);
                MDC.put("downstream", "added");
            });
            assertNull(StrongerContextHolder.getTraceId());
            assertEquals("invalid old", MDC.get("traceId"));
            assertEquals("keep", MDC.get("tag"));
            assertEquals("added", MDC.get("downstream"));
        }
        assertEquals(2, resolutions.get());
        assertEquals(0, generations.get());
    }

    @Test
    void rejectsMissingDuplicateCombinedAndMalformedCandidatesBeforeResolution() throws Exception {
        for (final String[] values : new String[][]{{}, {""}, {" "}, {" ok "}, {"a".repeat(65)}, {"a.b"},
                {"a", "a"}, {"a", "b"}, {"a,b"}, {"a, b"}, {"a\nb"}}) {
            final var request = incoming(values);
            request.addHeader("X-Trace-Id", "wrong-name");
            final var response = new MockHttpServletResponse();
            final String expected = "local-" + (generations.get() + 1);
            filter.doFilter(request, response, (req, res) -> assertCurrent(expected));
            assertThat(response.getHeaders(HEADER)).containsExactly(expected);
        }
        assertEquals(0, resolutions.get());
        assertEquals(11, generations.get());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void revalidatesBothExtensionsAndOnlyReportsFailureType(final CapturedOutput output) throws Exception {
        final TraceIdResolver brokenResolver = value -> {
            resolutions.incrementAndGet();
            throw new IllegalStateException("secret-resolver");
        };
        final TraceIdGenerator brokenGenerator = () -> {
            generations.incrementAndGet();
            throw new IllegalArgumentException("secret-generator");
        };
        final var request = incoming("secret-source");
        final var response = new MockHttpServletResponse();
        new StrongerContextFilter(TRUSTED, brokenGenerator, brokenResolver).doFilter(request, response,
                (req, res) -> assertThat(StrongerContextHolder.getTraceId()).matches("[a-f0-9]{32}"));
        assertEquals(1, generations.get());
        assertEquals(1, resolutions.get());
        assertThat(response.getHeader(HEADER)).matches("[a-f0-9]{32}");
        assertThat(output.getAll()).contains("IllegalStateException", "IllegalArgumentException").doesNotContain("secret-");
        new StrongerContextFilter(TRUSTED, this::generate, value -> "bad value")
                .doFilter(request, new MockHttpServletResponse(), (req, res) -> assertCurrent("local-2"));
        new StrongerContextFilter(TRUSTED, () -> "bad value", value -> null)
                .doFilter(request, new MockHttpServletResponse(),
                        (req, res) -> assertThat(StrongerContextHolder.getTraceId()).matches("[a-f0-9]{32}"));
    }

    @Test
    void skipsExistingAndCommittedHeadersAndIsolatesWriteFailures() throws Exception {
        final var existing = new MockHttpServletResponse();
        existing.addHeader(HEADER, "earlier");
        final var committed = new MockHttpServletResponse();
        committed.setCommitted(true);
        final var broken = new MockHttpServletResponse() {
            @Override
            public void setHeader(final String name, final String value) {
                throw new IllegalStateException("secret-header");
            }
        };
        final var count = new AtomicInteger();
        for (final var response : List.of(existing, committed, broken)) {
            filter.doFilter(incoming("accepted"), response, (req, res) -> {
                count.incrementAndGet();
                assertCurrent("accepted");
            });
        }
        assertThat(existing.getHeaders(HEADER)).containsExactly("earlier");
        assertFalse(committed.containsHeader(HEADER));
        assertEquals(3, count.get());
    }

    @Test
    void delegatesOriginalObjectsOnceAndPreservesEveryDeclaredFailure() {
        final var calls = new AtomicInteger();
        final var request = incoming("accepted");
        final var response = new MockHttpServletResponse();
        for (final Throwable failure : List.of(new IOException(), new ServletException(),
                new IllegalStateException(), new AssertionError("error"))) {
            final Throwable actual = assertThrows(Throwable.class, () -> filter.doFilter(request, response, (req, res) -> {
                calls.incrementAndGet();
                assertSame(request, req);
                assertSame(response, res);
                assertCurrent("accepted");
                switch (failure) {
                    case IOException io -> throw io;
                    case ServletException servlet -> throw servlet;
                    case RuntimeException runtime -> throw runtime;
                    default -> throw (Error) failure;
                }
            }));
            assertSame(failure, actual);
            assertCurrent(null);
            assertEquals(200, response.getStatus());
        }
        assertEquals(4, calls.get());
    }

    @Test
    void skipsSecondaryDispatches() throws Exception {
        for (final var type : List.of(DispatcherType.ASYNC, DispatcherType.ERROR, DispatcherType.FORWARD)) {
            final var request = incoming("ignored");
            request.setDispatcherType(type);
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> assertCurrent(null));
        }
        assertEquals(0, resolutions.get());
        assertEquals(0, generations.get());
    }

    private static MockHttpServletRequest incoming(final String... values) {
        final var request = new MockHttpServletRequest();
        for (final String value : values) {
            request.addHeader(HEADER, value);
        }
        return request;
    }

    private static void assertCurrent(final String expected) {
        assertEquals(expected, StrongerContextHolder.getTraceId());
        assertEquals(expected, MDC.get("traceId"));
    }
}
