package io.stronger.redis.annotation;


import java.lang.annotation.*;
import java.util.concurrent.TimeUnit;

/**
 * 自定义分布式锁注解
 *
 * <p>类型：annotation；源文件：RedissonLock.java</p>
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
     * key拼接模板
     *
     * @return {@link String }
     */
    String keyTemplate();

    /**
     * 后缀表达式，为空时候表示不需要后缀表达式，采用 SpEL
     * eg:
     * 1.不支持加固定后缀！！！ 目前spEl数据源是来自方法入参，要是需要固定后缀，放置在前缀就好了;
     * 2.访问参数 比如 methodName(String userId, String pageId)  ->"#arg0+'_'+#arg1";
     * 3.访问对象内属性 比如 methodName(UserBO userBO)  ->"#arg0.name";
     * 4.访问对象存在多个属性 比如 methodName(UserBO userBO, String pageId)  ->"#arg0.name+'_'+#arg1";
     *
     * @return s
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
