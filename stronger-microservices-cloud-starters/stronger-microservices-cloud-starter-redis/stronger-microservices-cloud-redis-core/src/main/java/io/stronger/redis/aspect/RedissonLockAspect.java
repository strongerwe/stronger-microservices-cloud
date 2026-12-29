package io.stronger.redis.aspect;


import io.stronger.common.CommonApiError;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.redis.annotation.RedissonLock;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.BridgeMethodResolver;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.StandardReflectionParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.regex.Pattern;


/**
 * 分布式锁AOP实现类
 *
 * <p>类型：class；源文件：RedissonLockAspect.java</p>
 * <p>创建时间：2026/12/27 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 1) // 先加锁，再进入默认事务通知，提交或回滚后才解锁。
public class RedissonLockAspect {

    private static final Pattern DYNAMIC_KEY = Pattern.compile("[^{}]*\\{[^{}]*}[^{}]*");
    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer discoverer = new StandardReflectionParameterNameDiscoverer();
    private final RedissonClient redissonClient;

    public RedissonLockAspect(final RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Around("@annotation(redissonLock)")
    public Object around(final ProceedingJoinPoint pjp, final RedissonLock redissonLock) throws Throwable {
        if (redissonLock.waitTime() < 0 ||
                (redissonLock.leaseMode() == RedissonLock.LeaseMode.FIXED && redissonLock.leaseTime() <= 0)) {
            throw new IllegalArgumentException("等待时间必须非负，固定租约必须大于 0");
        }
        final String lockKey = lockKey(redissonLock, pjp);
        final RLock lock = redissonClient.getLock(lockKey);
        boolean acquired;
        try {
            acquired = redissonLock.leaseMode() == RedissonLock.LeaseMode.WATCHDOG
                    ? lock.tryLock(redissonLock.waitTime(), redissonLock.unit())
                    : lock.tryLock(redissonLock.waitTime(), redissonLock.leaseTime(), redissonLock.unit());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // 抛出运行时异常交给事务边界处理；无事务时也不能产生二次异常。
            throw new BizRuntimeException("等待分布式锁时被中断", e);
        }
        if (!acquired) {
            throw new BizRuntimeException(CommonApiError.TRANS_LOCK_DOWN);
        }
        Throwable businessFailure = null;
        try {
            return pjp.proceed();
        } catch (Throwable e) {
            businessFailure = e;
            throw e;
        } finally {
            // 清理期间临时清除中断，避免同步 Redis 调用立即中断而无法释放；退出时恢复。
            boolean interrupted = Thread.interrupted();
            try {
                // 必须本次获取成功且仍由当前线程持有；失败/中断不释放外层重入锁。
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (Throwable releaseFailure) {
                if (businessFailure == null) {
                    throw releaseFailure;
                }
                if (businessFailure != releaseFailure) {
                    businessFailure.addSuppressed(releaseFailure);
                }
            } finally {
                if (interrupted || businessFailure instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private String lockKey(final RedissonLock lock, final ProceedingJoinPoint point) {
        final String template = lock.keyTemplate();
        final Method method = getMethod(point);
        final String error = method.getDeclaringClass().getName() + "." + method.getName() + " 的锁键无效，";
        if (!StringUtils.hasText(template)) {
            throw new IllegalArgumentException(error + "keyTemplate 不能为空");
        }
        if (!StringUtils.hasText(lock.suffix())) {
            // 固定键可包含 Redis 哈希标签，例如 job:{sync}。
            if (template.contains("{}")) {
                throw new IllegalArgumentException(error + "空占位符需要 suffix");
            }
            return template;
        }
        if (!DYNAMIC_KEY.matcher(template).matches()) {
            throw new IllegalArgumentException(error + "动态模板需要且只能有一个占位符");
        }
        final String value;
        try {
            value = resolve(lock.suffix(), method, point.getArgs());
        } catch (final RuntimeException ex) {
            throw new IllegalArgumentException(error + "无法计算 suffix，请核对参数名或使用 #p0 等索引", ex);
        }
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(error + "suffix 计算结果不能为空");
        }
        return template.substring(0, template.indexOf('{')) + value + template.substring(template.indexOf('}') + 1);
    }

    private String resolve(final String spel, final Method method, final Object[] args) {
        // 缺少参数名时也不能让复合表达式把缺失变量拼成字符串 "null"。
        final StandardEvaluationContext context = new StandardEvaluationContext() {
            @Override
            public Object lookupVariable(final String name) {
                final Object value = super.lookupVariable(name);
                if (value == null) {
                    throw new IllegalArgumentException("锁键变量未绑定或为空");
                }
                return value;
            }
        };
        final String[] paramNames = discoverer.getParameterNames(method);
        if (paramNames != null) {
            for (int i = 0; i < paramNames.length; i++) {
                context.setVariable(paramNames[i], args[i]);
            }
        }
        // 索引变量兜底（#arg0/#p0/#a0）
        for (int i = 0; i < args.length; i++) {
            context.setVariable("arg" + i, args[i]);
            context.setVariable("a" + i, args[i]);
            context.setVariable("p" + i, args[i]);
        }
        return parser.parseExpression(spel).getValue(context, String.class);
    }

    private static Method getMethod(final ProceedingJoinPoint pjp) {
        final MethodSignature signature = (MethodSignature) pjp.getSignature();
        final Method method = AopUtils.getMostSpecificMethod(signature.getMethod(), pjp.getTarget().getClass());
        return BridgeMethodResolver.findBridgedMethod(method);
    }
}
