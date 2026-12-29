package example.redis;

import io.stronger.common.exception.BizRuntimeException;
import io.stronger.redis.annotation.RedissonLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 通过真实 Redis 和可暂停的事务管理器验证锁的代理边界
 *
 * <p>类型：class；源文件：RedisTransactionLockTest.java</p>
 * <p>创建时间：2026/12/29 22:46</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/29
 */
@EnabledIfSystemProperty(named = "stronger.redis.test.port", matches = "[0-9]+")
class RedisTransactionLockTest {

    private final String prefix = "tx:" + UUID.randomUUID() + ":";
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RedisStarterTest.Application.class)
            .withPropertyValues("spring.data.redis.repositories.enabled=false",
                    "spring.data.redis.host=127.0.0.1",
                    "spring.data.redis.port=" + System.getProperty("stronger.redis.test.port"),
                    "stronger.redis.key-prefix=" + prefix)
            .withBean(Transactions.class)
            .withBean(Orders.class);

    @Test
    void commitKeepsTheLockAndContentionDoesNotOpenAnotherTransaction() {
        runner.run(context -> {
            final var orders = context.getBean(Orders.class);
            final var tx = context.getBean(Transactions.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final var entered = new CountDownLatch(1);
            final var release = new CountDownLatch(1);
            final var calls = new AtomicInteger();
            tx.onBegin = () -> tx.heldAtBegin = raw.hasKey(prefix + "order:42");
            tx.onCommit = () -> {
                entered.countDown();
                await(release);
            };

            final var first = CompletableFuture.runAsync(() -> orders.update("42", calls::incrementAndGet));
            try {
                await(entered);
                assertThat(tx.heldAtBegin).isTrue();
                assertThat(raw.hasKey(prefix + "order:42")).isTrue();
                tx.onCommit = () -> {};
                assertThatThrownBy(() -> orders.update("42", calls::incrementAndGet))
                        .isInstanceOf(BizRuntimeException.class);
                assertThat(tx.starts.get()).isOne();
                assertThat(calls.get()).isOne();
                orders.update("43", () -> assertThat(raw.hasKey(prefix + "order:43")).isTrue());
            } finally {
                release.countDown();
                first.get(15, TimeUnit.SECONDS);
            }
            assertThat(raw.hasKey(prefix + "order:42")).isFalse();
            orders.update("42", calls::incrementAndGet);
            assertThat(calls.get()).isEqualTo(2);
        });
    }

    @Test
    void rollbackIsProtectedButTheCallerOwnsAnExistingTransaction() {
        runner.run(context -> {
            final var orders = context.getBean(Orders.class);
            final var tx = context.getBean(Transactions.class);
            final var raw = context.getBean(StringRedisTemplate.class);
            final String key = prefix + "order:42";
            final var failure = new IllegalStateException("rollback");
            tx.onRollback = () -> assertThat(raw.hasKey(key)).isTrue();
            assertThatThrownBy(() -> orders.update("42", () -> { throw failure; })).isSameAs(failure);
            assertThat(raw.hasKey(key)).isFalse();

            new TransactionTemplate(tx).executeWithoutResult(status -> {
                orders.update("42", () -> assertThat(raw.hasKey(key)).isTrue());
                assertThat(raw.hasKey(key)).isFalse();
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            });
            assertThat(tx.starts.get()).isEqualTo(2);
        });
    }

    @Test
    void invalidSuffixDoesNotStartTransactionOrRunBusiness() {
        runner.run(context -> {
            final var orders = context.getBean(Orders.class);
            final var tx = context.getBean(Transactions.class);
            final var calls = new AtomicInteger();
            assertThatThrownBy(() -> orders.update(null, calls::incrementAndGet))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("update");
            assertThat(tx.starts.get()).isZero();
            assertThat(calls.get()).isZero();
        });
    }

    private static void await(final CountDownLatch latch) {
        try {
            assertThat(latch.await(15, TimeUnit.SECONDS)).isTrue();
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }

    /**
     * 模拟同时开启事务与分布式锁的订单服务
     *
     * <p>类型：class；源文件：RedisTransactionLockTest.java</p>
     * <p>创建时间：2026/12/29 22:46</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/29
     */
    static class Orders {
        @RedissonLock(keyTemplate = "order:{}", suffix = "#p0", waitTime = 0)
        @Transactional
        public void update(final String id, final Runnable work) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            work.run();
        }
    }

    /**
     * 记录事务边界并支持在提交和回滚时观察实际锁键
     *
     * <p>类型：class；源文件：RedisTransactionLockTest.java</p>
     * <p>创建时间：2026/12/29 22:46</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/29
     */
    static class Transactions extends AbstractPlatformTransactionManager {
        private final AtomicInteger starts = new AtomicInteger();
        private Runnable onBegin = () -> {};
        private Runnable onCommit = () -> {};
        private Runnable onRollback = () -> {};
        private boolean heldAtBegin;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected boolean isExistingTransaction(final Object transaction) {
            return TransactionSynchronizationManager.isActualTransactionActive();
        }

        @Override
        protected void doBegin(final Object transaction, final TransactionDefinition definition) {
            starts.incrementAndGet();
            onBegin.run();
        }

        @Override
        protected void doCommit(final DefaultTransactionStatus status) {
            onCommit.run();
        }

        @Override
        protected void doRollback(final DefaultTransactionStatus status) {
            onRollback.run();
        }
    }
}
