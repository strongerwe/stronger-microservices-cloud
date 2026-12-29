package io.stronger.redis.annotation;


import java.lang.annotation.*;
import java.util.concurrent.TimeUnit;

/**
 * 自定义分布式锁注解
 *
 * <p>类型：@interface；源文件：RedissonLock.java</p>
 * <p>创建时间：2026/12/27 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Documented
public @interface RedissonLock {

    /**
     * 固定键或带单个占位符的动态模板，例如 {@code "lock:order:{}"}。
     */
    String keyTemplate();

    /**
     * 动态键的 SpEL 表达式，例如 {@code "#p0.id"} 或 {@code "#arg0 + '_' + #arg1"}。
     * 命名变量需要保留参数名。未绑定变量、空结果和空白结果会在获取锁前报错。
     */
    String suffix() default "";

    /**
     * 等待锁的时间
     */
    long waitTime() default 3;

    /**
     * 默认使用 watchdog 自动续期；有明确执行上界时才选择 FIXED。
     */
    LeaseMode leaseMode() default LeaseMode.WATCHDOG;

    /**
     * 分布式锁租约模式
     *
     * <p>类型：enum；源文件：RedissonLock.java</p>
     * <p>创建时间：2026/12/27 20:20</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    enum LeaseMode {WATCHDOG, FIXED}

    /**
     * FIXED 模式的锁租约，必须大于 0；WATCHDOG 模式忽略此值。
     */
    long leaseTime() default 10;

    /**
     * 单位
     *
     * @return {@link TimeUnit }
     */
    TimeUnit unit() default TimeUnit.SECONDS;
}
