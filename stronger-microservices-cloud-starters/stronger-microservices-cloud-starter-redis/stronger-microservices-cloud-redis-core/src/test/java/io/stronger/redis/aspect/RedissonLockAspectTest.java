package io.stronger.redis.aspect;

import io.stronger.common.exception.BizRuntimeException;
import io.stronger.redis.annotation.RedissonLock;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证锁键生成、获取失败、中断与释放时的异常约定
 *
 * <p>类型：class；源文件：RedissonLockAspectTest.java</p>
 * <p>创建时间：2026/12/29 22:47</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/29
 */
class RedissonLockAspectTest {

    private final List<String> keys = new ArrayList<>();
    private final Operations target = new Operations();
    private final Operations service = createService();
    private boolean available = true;
    private boolean owner = true;
    private InterruptedException interruption;
    private RuntimeException releaseFailure;
    private int releases;
    private int attempts;

    @Test
    void aliasesAndFixedKeysAreStable() {
        service.byName("42");
        service.byIndex("42");
        service.byAlias("42");
        service.byArgument("42");
        service.fixed();
        assertEquals(List.of("order:42", "order:42", "order:42", "order:42", "job:{sync}"), keys);
        assertEquals(5, releases);
    }

    @Test
    void rejectsInvalidKeysBeforeCallingRedis() {
        assertThrows(IllegalArgumentException.class, () -> service.byIndex(null));
        assertThrows(IllegalArgumentException.class, () -> service.byIndex("  "));
        assertThrows(IllegalArgumentException.class, service::missingSuffix);
        assertThrows(IllegalArgumentException.class, () -> service.noSlot("42"));
        assertThrows(IllegalArgumentException.class, () -> service.extraSlot("42"));
        assertThrows(IllegalArgumentException.class, () -> service.incomplete("42"));
        assertThrows(IllegalArgumentException.class, () -> service.invalidExpression("42"));
        assertThrows(IllegalArgumentException.class, () -> service.badIndex("42"));
        final var error = assertThrows(IllegalArgumentException.class, () -> service.missingName("sensitive"));
        assertTrue(error.getMessage().contains("missingName"));
        assertFalse(error.getMessage().contains("sensitive"));
        assertNotNull(error.getCause());
        assertTrue(keys.isEmpty());
        assertEquals(0, target.calls);
    }

    @Test
    void failedAcquisitionNeverUnlocksAnOuterLock() {
        available = false;
        assertThrows(BizRuntimeException.class, service::fixed);
        assertEquals(0, target.calls);
        assertEquals(0, releases);
    }

    @Test
    void waitingInterruptionIsPreservedWithoutATransaction() {
        interruption = new InterruptedException();
        try {
            assertSame(interruption, assertThrows(BizRuntimeException.class, service::fixed).getCause());
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(0, releases);
            assertEquals(0, target.calls);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void lostOwnershipAndReleaseFailuresPreserveBusinessOutcome() {
        owner = false;
        service.fixed();
        assertEquals(0, releases);
        owner = true;
        releaseFailure = new IllegalStateException("release");
        assertSame(releaseFailure, assertThrows(IllegalStateException.class, service::fixed));
        final var business = new IllegalArgumentException("failure");
        assertSame(business, assertThrows(IllegalArgumentException.class, () -> service.fail(business)));
        assertArrayEquals(new Throwable[]{releaseFailure}, business.getSuppressed());
    }

    @Test
    void nestedCallsReleaseOnlyTheirOwnAcquisition() {
        service.nested(() -> {
            service.fixed();
            assertEquals(2, attempts);
            assertEquals(1, releases);
        });
        assertEquals(2, releases);
    }

    private Operations createService() {
        final RLock lock = proxy(RLock.class, (instance, method, args) -> switch (method.getName()) {
            case "tryLock" -> {
                attempts++;
                if (interruption != null) throw interruption;
                yield available;
            }
            case "isHeldByCurrentThread" -> owner;
            case "unlock" -> {
                releases++;
                if (releaseFailure != null) throw releaseFailure;
                yield null;
            }
            default -> throw new AssertionError(method);
        });
        final RedissonClient client = proxy(RedissonClient.class, (instance, method, args) -> {
            if (!"getLock".equals(method.getName())) throw new AssertionError(method);
            keys.add((String) args[0]);
            return lock;
        });
        final var factory = new AspectJProxyFactory(target);
        factory.addAspect(new RedissonLockAspect(client));
        return factory.getProxy();
    }

    private static <T> T proxy(final Class<T> type, final InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    /**
     * 用于代理测试的固定键和动态键调用入口
     *
     * <p>类型：class；源文件：RedissonLockAspectTest.java</p>
     * <p>创建时间：2026/12/29 22:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/29
     */
    static class Operations {
        private int calls;

        @RedissonLock(keyTemplate = "order:{}", suffix = "#orderId")
        public void byName(final String orderId) { calls++; }

        @RedissonLock(keyTemplate = "order:{id}", suffix = "#p0")
        public void byIndex(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}", suffix = "#a0")
        public void byAlias(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}", suffix = "#arg0")
        public void byArgument(final String id) { calls++; }

        @RedissonLock(keyTemplate = "job:{sync}", leaseMode = RedissonLock.LeaseMode.FIXED)
        public void fixed() { calls++; }

        @RedissonLock(keyTemplate = "job:{sync}")
        public void nested(final Runnable inner) { inner.run(); }

        @RedissonLock(keyTemplate = "job:sync")
        public void fail(final RuntimeException failure) { throw failure; }

        @RedissonLock(keyTemplate = "order:{}")
        public void missingSuffix() { calls++; }

        @RedissonLock(keyTemplate = "order", suffix = "#p0")
        public void noSlot(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}:{}", suffix = "#p0")
        public void extraSlot(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{", suffix = "#p0")
        public void incomplete(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}", suffix = "#p0 +")
        public void invalidExpression(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}", suffix = "#p1")
        public void badIndex(final String id) { calls++; }

        @RedissonLock(keyTemplate = "order:{}", suffix = "#unknown + ':' + #p0")
        public void missingName(final String id) { calls++; }
    }
}
