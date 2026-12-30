package io.stronger.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.slf4j.MDC;
import org.slf4j.helpers.NOPMDCAdapter;
import org.slf4j.spi.MDCAdapter;

import java.io.IOException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.stronger.context.StrongerContextHolder.callWith;
import static io.stronger.context.StrongerContextHolder.getTraceId;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证跟踪号边界、同步作用域恢复和线程隔离
 *
 * <p>类型：class；源文件：StrongerContextHolderTest.java</p>
 * <p>创建时间：2026/12/30 12:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Isolated
class StrongerContextHolderTest {

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void acceptsOnlyOneCompleteIdentifier() {
        assertFalse(StrongerContext.isValidTraceId(null));
        for (final String invalid : new String[]{"", "a".repeat(65), "a,b", "a a", "a\n", "值", "a.b"}) {
            assertThrows(IllegalArgumentException.class, () -> new StrongerContext(invalid));
        }
        for (final String valid : new String[]{"1", "AZ09_-ab".repeat(8)}) {
            assertEquals(valid, new StrongerContext(valid).traceId());
        }
        final String first = TraceIdGenerator.randomTraceId();
        final String second = TraceIdGenerator.randomTraceId();
        assertTrue(first.matches("[a-f0-9]{32}"));
        assertTrue(second.matches("[a-f0-9]{32}"));
        assertNotEquals(first, second);
    }

    @Test
    void restoresOuterScopeOnReturnAndOnCheckedException() {
        assertCurrent(null);
        final IOException failure = new IOException();
        final String result = callWith(new StrongerContext("A"), () -> {
            assertCurrent("A");
            assertEquals("B", callWith(new StrongerContext("B"), StrongerContextHolder::getTraceId));
            assertCurrent("A");
            assertSame(failure, assertThrows(IOException.class, () -> callWith(new StrongerContext("B"), () -> {
                assertCurrent("B");
                throw failure;
            })));
            assertCurrent("A");
            return getTraceId();
        });
        assertEquals("A", result);
        assertCurrent(null);
    }

    @Test
    void restoresHostKeyIncludingExplicitNullAndLeavesOtherKeysAlone() {
        MDC.put("tag", "keep");
        for (final String old : new String[]{"host", "not valid", "", null}) {
            MDC.put("traceId", old);
            assertNull(getTraceId());
            assertNull(getTraceId());
            assertEquals(old, MDC.get("traceId"));
            callWith(new StrongerContext("current"), () -> {
                assertCurrent("current");
                MDC.put("other", "new");
                return null;
            });
            assertNull(getTraceId());
            assertTrue(MDC.getCopyOfContextMap().containsKey("traceId"));
            assertEquals(old, MDC.get("traceId"));
            assertEquals("keep", MDC.get("tag"));
            assertEquals("new", MDC.get("other"));
        }
    }

    @Test
    void cleansUpBetweenCallsOnOneWorker() throws Exception {
        try (final var pool = Executors.newSingleThreadExecutor()) {
            for (final String id : new String[]{"first", "error", "third"}) {
                pool.submit(() -> {
                    assertCurrent(null);
                    final RuntimeException failure = new IllegalStateException();
                    try {
                        callWith(new StrongerContext(id), () -> {
                            assertCurrent(id);
                            if ("error".equals(id)) {
                                throw failure;
                            }
                            return null;
                        });
                        assertNotEquals("error", id);
                    } catch (final RuntimeException actual) {
                        assertSame(failure, actual);
                    }
                    assertCurrent(null);
                }).get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void overlappingScopesStayOnTheirOwnThread() throws Exception {
        final var barrier = new CyclicBarrier(2);
        try (final var pool = Executors.newFixedThreadPool(2)) {
            final var left = pool.submit(() -> checkOverlap("left", barrier));
            final var right = pool.submit(() -> checkOverlap("right", barrier));
            left.get(10, TimeUnit.SECONDS);
            right.get(10, TimeUnit.SECONDS);
        }
    }

    private static Void checkOverlap(final String id, final CyclicBarrier barrier) throws Exception {
        assertCurrent(null);
        callWith(new StrongerContext(id), () -> {
            barrier.await(5, TimeUnit.SECONDS);
            assertCurrent(id);
            barrier.await(5, TimeUnit.SECONDS);
            return null;
        });
        assertCurrent(null);
        return null;
    }

    @Test
    void holderWorksWithoutMdcAndCleanupCannotReplaceBusinessFailure() throws Exception {
        // SLF4J 的适配器是全局状态，仅在隔离测试中临时替换。
        final var setter = MDC.class.getDeclaredMethod("setMDCAdapter", MDCAdapter.class);
        setter.setAccessible(true);
        final var saved = MDC.getMDCAdapter();
        try {
            setter.invoke(null, new NOPMDCAdapter());
            assertEquals("A", callWith(new StrongerContext("A"), StrongerContextHolder::getTraceId));
            final var failure = new IllegalArgumentException("business");
            setter.invoke(null, new NOPMDCAdapter() {
                @Override
                public void remove(final String key) {
                    throw new IllegalStateException("cleanup");
                }
            });
            assertSame(failure, assertThrows(IllegalArgumentException.class, () -> callWith(new StrongerContext("B"), () -> {
                assertEquals("B", getTraceId());
                throw failure;
            })));
            assertNull(getTraceId());
        } finally {
            setter.invoke(null, saved);
        }
    }

    private static void assertCurrent(final String expected) {
        assertEquals(expected, getTraceId());
        assertEquals(expected, MDC.get("traceId"));
    }
}
